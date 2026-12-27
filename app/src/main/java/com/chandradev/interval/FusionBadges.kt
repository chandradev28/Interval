// Fusion format and matching behavior adapted from NuvioMobile c607973 (GPL-3.0). See NUVIO.md.
package com.chandradev.interval

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Locale
import kotlin.math.round

internal const val FUSION_LIMIT = 3

internal data class FusionBadge(
    val name: String,
    val group: String,
    val image: String?,
    val fill: Int?,
    val text: Int?,
    val border: Int?,
    val pattern: Regex?
) {
    val identity = (image ?: name).lowercase()
}

internal data class BadgeSection(val title: String, val badges: List<FusionBadge>)

private val whitespace = Regex("""\s+""")
private fun List<String>.normalizedFields() = map { it.take(2048).trim().replace(whitespace, " ") }
    .filter { it.isNotEmpty() }.distinct()

internal class FusionPack(
    val url: String,
    val payload: String,
    val badges: List<FusionBadge>,
    val groups: Map<String, String>
) {
    val enabled = badges.filter { it.pattern != null }
    val label = url.substringBefore('?')
    val sections: List<BadgeSection> by lazy {
        val grouped = badges.groupBy { it.group }
        val known = groups.mapNotNull { (id, title) -> grouped[id]?.let { BadgeSection(title, it) } }
        val other = badges.filter { it.group !in groups }
        if (other.isEmpty()) known else known + BadgeSection("Other", other)
    }

    // Each pack owns its cache, so refreshing even the same URL discards stale matches.
    private val cache = object : LinkedHashMap<List<String>, List<FusionBadge>>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String>, List<FusionBadge>>) = size > 512
    }

    fun streamBadges(fields: List<String>, check: () -> Unit = {}): List<FusionBadge> {
        val parts = fields.normalizedFields()
        if (parts.isEmpty()) return emptyList()
        synchronized(cache) { cache[parts]?.let { return it } }
        val inputs = if (parts.size > 1) parts + parts.joinToString(" ").take(4096) else parts
        val result = match(null, inputs, check)
        synchronized(cache) { cache[parts] = result }
        return result
    }

    // An actual decoder match takes precedence over metadata for that entire group.
    fun playerBadges(playback: String, fields: List<String>, check: () -> Unit = {}) =
        match(playback.takeIf { it.isNotBlank() }, fields.normalizedFields(), check)

    private fun match(playback: String?, fields: List<String>, check: () -> Unit): List<FusionBadge> {
        val hits = if (playback == null) emptySet() else enabled.filterTo(mutableSetOf()) {
            check()
            it.matches(playback)
        }
        val covered = hits.mapNotNullTo(mutableSetOf()) { it.group.takeIf(String::isNotBlank) }
        // Some packs have surround badges but no stereo badge. An actual stereo track
        // still supersedes a surround label from the release filename.
        if (playback != null && playback.split(' ').any { it in setOf("1.0", "2.0", "5.1", "7.1") }) {
            groups.filterValues { it.equals("Audio Channels", true) || it.equals("Channels", true) }
                .keys.forEach(covered::add)
        }
        return enabled.filter { rule ->
            check()
            rule in hits || (rule.group !in covered && fields.any(rule::matches))
        }.distinctBy { it.identity }
    }
}

private fun FusionBadge.matches(value: String): Boolean = try {
    pattern?.containsMatchIn(value) == true
} catch (_: StackOverflowError) {
    false
}

internal fun fusionUrl(raw: String): String {
    val url = requireNotNull(raw.trim().toHttpUrlOrNull())
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.toString().length <= 4096)
    return url.newBuilder().fragment(null).build().toString()
}

private fun JSONObject.badgeColor(key: String): Int? {
    val hex = text(key)?.removePrefix("#") ?: return null
    return when (hex.length) {
        6 -> "FF$hex"
        8 -> hex
        else -> null
    }?.toLongOrNull(16)?.toInt()
}

// Reject nested unlimited repetitions before trying a downloaded expression on stream text.
private val nestedRepetition = Regex("""\([^()]*[+*]\s*\)\s*[+*]""")
private fun compileRule(pattern: String): Regex? {
    if (pattern.length > 2048 || nestedRepetition.containsMatchIn(pattern)) return null
    return try {
        Regex(pattern)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: StackOverflowError) {
        null
    }
}

internal fun parseFusionPack(rawUrl: String, payload: String): FusionPack {
    val url = fusionUrl(rawUrl)
    val base = url.toHttpUrl()
    require(payload.length <= 1_000_000)
    val data = JSONObject(payload.removePrefix("\uFEFF"))
    val groups = linkedMapOf<String, String>()
    data.rows("groups").forEachIndexed { i, group ->
        val id = group.text("id") ?: return@forEachIndexed
        groups[id] = group.text("name")?.take(90) ?: "Group ${i + 1}"
    }
    require((data.optJSONArray("filters")?.length() ?: 0) in 1..512)
    val badges = data.rows("filters").mapNotNull { row ->
        val name = row.text("name")?.take(100) ?: return@mapNotNull null
        val pattern = row.text("pattern") ?: return@mapNotNull null
        val compiled = compileRule(pattern) ?: return@mapNotNull null
        val image = (row.text("imageURL") ?: row.text("imageUrl"))?.let { path ->
            base.resolve(path)?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }?.toString()
        }
        FusionBadge(name, row.text("groupId").orEmpty(), image,
            row.badgeColor("tagColor").takeIf { row.text("tagStyle").equals("filled", true) },
            row.badgeColor("textColor"), row.badgeColor("borderColor"),
            compiled.takeIf { row.optBoolean("isEnabled", true) })
    }
    require(badges.isNotEmpty())
    return FusionPack(url, payload, badges, groups)
}

private val sizeLabel = Regex("""(?i)\b(\d+(?:[.,]\d+)?)\s*([KMGT])i?B\b""")

internal fun streamSizeLabel(bytes: Long?, text: String): String? {
    if (bytes != null && bytes > 0) {
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 1024 -> "${round(mb / 1024 * 10) / 10} GB"
            mb >= 1 -> "${round(mb).toLong()} MB"
            else -> "${(bytes / 1024).coerceAtLeast(1)} KB"
        }
    }
    val match = sizeLabel.find(text) ?: return null
    val number = match.groupValues[1].replace(',', '.')
    if ((number.toDoubleOrNull() ?: 0.0) <= 0) return null
    return "$number ${match.groupValues[2].uppercase(Locale.ROOT)}B"
}
