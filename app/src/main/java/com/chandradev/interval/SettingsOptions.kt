package com.chandradev.interval

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException

internal val regions = linkedMapOf(
    "IN" to "India", "US" to "United States", "GB" to "United Kingdom", "AU" to "Australia",
    "BR" to "Brazil", "CA" to "Canada", "FR" to "France", "DE" to "Germany", "ID" to "Indonesia",
    "IT" to "Italy", "JP" to "Japan", "MX" to "Mexico", "NZ" to "New Zealand", "PH" to "Philippines",
    "SG" to "Singapore", "ZA" to "South Africa", "KR" to "South Korea", "ES" to "Spain", "AE" to "United Arab Emirates"
)

internal val metadataLanguages = linkedMapOf(
    "en-US" to "English", "hi-IN" to "Hindi", "bn-IN" to "Bengali", "gu-IN" to "Gujarati",
    "kn-IN" to "Kannada", "ml-IN" to "Malayalam", "mr-IN" to "Marathi", "pa-IN" to "Punjabi",
    "ta-IN" to "Tamil", "te-IN" to "Telugu", "ar-SA" to "Arabic", "zh-CN" to "Chinese",
    "fr-FR" to "French", "de-DE" to "German", "it-IT" to "Italian", "ja-JP" to "Japanese",
    "ko-KR" to "Korean", "pt-BR" to "Portuguese", "es-ES" to "Spanish"
)

internal fun regionalServices(services: List<Service>, market: String): List<Service> =
    (shortlist(services, market) + services.map { it.copy(market = market) }).distinctBy { it.id }.take(20)

@Composable
internal fun ProviderPreferences(library: Library, guideOnly: Boolean = false, integrations: () -> Unit) {
    val api = LocalConnections.current
    val region = library.market
    val shows = guideOnly || library.homeShows
    val chosen = if (guideOnly) library.guideProviders else library.providers
    val choose: (List<Int>) -> Unit = { if (guideOnly) library.chooseGuideProviders(it) else library.chooseServices(it) }
    var choices by remember(region, shows) { mutableStateOf(emptyList<Service>()) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf(false) }
    if (guideOnly) SettingsHint("Select services for TV Guide in ${regions[region]}. These choices are shared with the Shows filter in Explore.")
    else SettingsHint("Choose services to filter Explore in ${regions[region]}. Services selected under Shows also appear in TV Guide. Select All services to clear the filter.")
    if (!api.enabled(Provider.TMDB)) {
        SettingsGroup("Connect a source") {
            SettingsLink(Icons.Rounded.Extension, "Integrations", accentText, true, integrations)
        }
        return
    }
    LaunchedEffect(region, shows, retry, api.revision) {
        loading = true
        issue = false
        try {
            val type = if (shows) "tv" else "movie"
            val res = api.query("watch/providers/$type?watch_region=$region&language=en-US")
            choices = regionalServices(res.rows("results").mapNotNull { it.service() }, region)
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            issue = true
        } finally { loading = false }
    }
    if (!guideOnly) SettingsGroup("Explore") {
        SettingsOption("Movies", !shows) { library.chooseHomeShows(false) }
        SettingsOption("Shows", shows) { library.chooseHomeShows(true) }
    }
    SettingsGroup("Services") {
        SettingsOption(if (guideOnly) "No extra services" else "All services", chosen.isEmpty()) { choose(emptyList()) }
        choices.forEach { item ->
            val selected = item.id in chosen
            SettingsOption(item.name, selected, {
                AsyncImage(item.logo, null, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
            }) {
                choose(if (selected) chosen - item.id else chosen + item.id)
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = accentText)
        else if (issue) SettingsLink(Icons.Rounded.Refresh, "Retry", accentText, true) { retry++ }
        else if (choices.isEmpty()) SettingsHint("No services listed for this region.")
    }
}

private enum class Launcher(val drawable: Int) {
    Classic(R.drawable.interval), Solar(R.drawable.interval_solar),
    Ocean(R.drawable.interval_ocean), Rose(R.drawable.interval_rose);

    fun component(context: Context) = ComponentName(context.packageName, MainActivity::class.java.name.substringBeforeLast('.') + ".Launcher$name")

    fun enabled(context: Context): Boolean = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == Classic
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    fun select(context: Context) {
        val manager = context.packageManager
        // Enable the replacement first so there is always a launchable entry.
        manager.setComponentEnabledSetting(component(context), PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP)
        entries.filter { it != this && it.enabled(context) }.forEach {
            manager.setComponentEnabledSetting(it.component(context), PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
        }
    }
}

@Composable
internal fun LauncherSettings() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(Launcher.entries.firstOrNull { it.enabled(context) } ?: Launcher.Classic) }
    var error by remember { mutableStateOf(false) }
    SettingsGroup("Home screen icon") {
        Launcher.entries.forEach { icon ->
            SettingsOption(icon.name, icon == selected, {
                Image(painterResource(icon.drawable), null, Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)))
            }) {
                error = runCatching { icon.select(context); selected = icon }.isFailure
            }
        }
    }
    SettingsHint(if (error) "Your launcher couldn’t change icons. Try again."
        else "Your launcher may take a moment to show the new icon.")
}
