package com.chandradev.interval

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import kotlinx.coroutines.*

internal enum class BadgeScale(val height: Int, val min: Int, val max: Int) {
    Stream(16, 34, 92), Player(13, 28, 78), Preview(18, 38, 112)
}

private object BadgeImages {
    private var loader: ImageLoader? = null
    @Synchronized fun get(context: Context) = loader ?: ImageLoader.Builder(context.applicationContext)
        .components { add(OkHttpNetworkFetcherFactory(badgeImageClient())) }
        .build().also { loader = it }
}

@Composable
internal fun FusionChip(badge: FusionBadge, scale: BadgeScale) {
    val shape = RoundedCornerShape(4.dp)
    var failed by remember(badge.image) { mutableStateOf(false) }
    val frame = Modifier.background(badge.fill?.let { Color(it) } ?: Color.Transparent, shape)
        .then(badge.border?.let { Modifier.border(1.dp, Color(it), shape) } ?: Modifier)
    if (badge.image != null && !failed) {
        AsyncImage(badge.image, badge.name, imageLoader = BadgeImages.get(LocalContext.current),
            modifier = frame.height(scale.height.dp).widthIn(scale.min.dp, scale.max.dp),
            contentScale = ContentScale.Fit, onError = { failed = true })
    } else {
        Text(badge.name, frame.padding(horizontal = 4.dp), fontSize = (scale.height - 3).sp,
            lineHeight = scale.height.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            color = badge.text?.let { Color(it) }?.takeIf { it.alpha > 0f } ?: LocalContentColor.current)
    }
}

@Composable
internal fun BadgeStrip(badges: List<FusionBadge>, scale: BadgeScale, size: String? = null) {
    if (badges.isEmpty() && size == null) return
    Row(Modifier.padding(vertical = if (scale == BadgeScale.Player) 2.dp else 5.dp)
        .horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        badges.forEach { FusionChip(it, scale) }
        if (size != null) Text("SIZE $size", Modifier.background(Color.White.copy(.13f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 11.sp, lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

internal val badgeDispatcher = Dispatchers.Default.limitedParallelism(2)

@Composable
internal fun RowScope.StreamCardText(stream: StreamChoice, provider: String, display: StreamLayout, compact: Boolean = false) {
    val pack = display.activePack
    val size = stream.sizeLabel.takeIf { display.showSize }
    key(stream, pack, provider) {
        val badges by produceState<List<FusionBadge>>(emptyList()) {
            if (pack != null) value = withContext(badgeDispatcher) {
                pack.streamBadges(stream.badgeFields(provider)) { ensureActive() }
            }
        }
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            if (display.position == BadgePosition.Top) BadgeStrip(badges, BadgeScale.Stream, size)
            Text(stream.name, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            if (stream.description.isNotBlank()) Text(stream.description,
                Modifier.padding(top = 4.dp), color = Color.White.copy(.72f),
                fontSize = if (compact) 13.sp else 14.sp, lineHeight = if (compact) 18.sp else 20.sp)
            if (display.position == BadgePosition.Bottom) BadgeStrip(badges, BadgeScale.Stream, size)
        }
    }
}

@Composable
internal fun StreamProviderLogo(logo: String?, name: String) {
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo != null && !failed) AsyncImage(logo, null, Modifier.size(30.dp),
        contentScale = ContentScale.Fit, onError = { failed = true })
    else Icon(Icons.Rounded.Extension, null, Modifier.size(24.dp), tint = muted)
    Text(name, Modifier.padding(top = 5.dp), color = muted, fontSize = 11.sp,
        lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}
