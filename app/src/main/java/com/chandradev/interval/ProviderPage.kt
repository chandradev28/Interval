package com.chandradev.interval

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ProviderPage(connections: Connections, back: () -> Unit) {
    var expanded by remember { mutableStateOf<Provider?>(null) }
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        Column(Modifier.fillMaxSize().topGlow().navigationBarsPadding().imePadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            PageHeader("API keys", back)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 175.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Connect TMDB for discovery, cast and trailers. Add other sources for ratings and episode names.",
                    color = muted, fontSize = 14.sp, lineHeight = 20.sp)
                Provider.entries.forEach { provider ->
                    key(provider) {
                        ProviderCard(provider, connections, expanded == provider) {
                            expanded = if (expanded == provider) null else provider
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(17.dp), tint = lavender)
                    Text("Keys are encrypted on this device and sent only to the service you choose. Removing a key disconnects Interval.",
                        color = muted, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(
    provider: Provider, connections: Connections, expanded: Boolean, expand: () -> Unit
) {
    val saved = connections.saved(provider)
    val active = connections.enabled(provider)
    val accent = when (provider) {
        Provider.TMDB -> Color(0xff64d7e8)
        Provider.MDBLIST -> Color(0xffffc773)
        Provider.SERIESGRAPH -> Color(0xff67e1ae)
        Provider.TVDB -> Color(0xff82dcac)
    }
    val icon = when (provider) {
        Provider.TMDB -> Icons.Rounded.Movie
        Provider.MDBLIST -> Icons.Rounded.Star
        Provider.SERIESGRAPH -> Icons.Rounded.BarChart
        Provider.TVDB -> Icons.Rounded.Tv
    }
    val shape = RoundedCornerShape(21.dp)
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val runAction: (String, suspend () -> Unit) -> Unit = { success, action ->
        if (!busy) {
            busy = true
            message = null
            scope.launch {
                try {
                    action()
                    failed = false
                    message = success
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failed = true
                    message = providerHint(error)
                } finally {
                    busy = false
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().glass(shape, accent.copy(if (expanded) .065f else .012f))
        .animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = expand)
            .padding(horizontal = 15.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(45.dp).background(accent.copy(.14f), RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(provider.label, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(provider.summary, color = muted, fontSize = 13.sp, lineHeight = 17.sp)
                if (saved) Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    val status = if (active) Color(0xff85dbba) else muted
                    Box(Modifier.size(6.dp).background(status, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text(if (active) "Connected" else "Paused", color = status, fontSize = 12.sp)
                }
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = accent, strokeWidth = 2.dp)
            else Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                if (expanded) "Close" else "Configure", tint = muted)
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = Color.White.copy(.1f))
                if (saved) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (provider == Provider.SERIESGRAPH) "Use for episode ratings" else "Use for title details", modifier = Modifier.weight(1f), fontSize = 15.sp)
                        GlassSwitch(active, { connections.enable(provider, it) }, enabled = !busy)
                    }
                }
                // Discard unsaved input on exit, rotation and process recreation.
                CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                    var draft by remember { mutableStateOf("") }
                    var pin by remember { mutableStateOf("") }
                    val tv = provider == Provider.TVDB
                    SecretField(draft, if (saved) "Replacement API key" else "API key", !busy, tv) {
                        draft = it
                        message = null
                    }
                    if (tv) SecretField(pin, "Subscriber PIN (if required)", !busy, false) {
                        pin = it
                        message = null
                    }
                    if (provider == Provider.SERIESGRAPH) Text(
                        "Series Graph scores appear first. TMDB fills in missing episode ratings.",
                        fontSize = 13.sp, color = muted)
                    if (provider == Provider.TMDB) Text("Paste a v3 API key or API read access token. A Bearer prefix is optional.",
                        fontSize = 12.sp, color = muted)
                    GlassButton(onClick = {
                        runAction("Verified and saved on this device.") {
                            val key = if (provider == Provider.TMDB) normalizeTmdb(draft) else draft.trim()
                            val candidate = Credential(key, pin.trim())
                            connections.verify(provider, candidate)
                            draft = ""
                            pin = ""
                        }
                    }, enabled = !busy && draft.isNotBlank(), modifier = Modifier.fillMaxWidth().background(accent.copy(.19f), pill)) {
                        Text(if (saved) "Verify and replace" else "Verify and save", fontWeight = FontWeight.SemiBold)
                    }
                }
                message?.let {
                    Text(it, fontSize = 13.sp, lineHeight = 18.sp,
                        color = if (failed) Color(0xffffa7a0) else Color(0xff84dfbe))
                }
                Text("Get a ${provider.label} key ↗", color = lavender, fontSize = 14.sp,
                    modifier = Modifier.clickable { uri.openUri(provider.website) }.padding(vertical = 7.dp))
                if (saved) {
                    var confirm by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        GlassButton(enabled = !busy, onClick = {
                            runAction("Saved key verified.") { connections.verify(provider, null) }
                        }) { Text("Test saved key", color = Color.White) }
                        GlassButton(enabled = !busy, onClick = { confirm = true }) { Text("Remove") }
                    }
                    if (confirm) GlassDialog(onDismissRequest = { confirm = false },
                        title = { Text("Disconnect ${provider.label}?") },
                        text = { Text("This removes the key from this device. Your library stays intact.") },
                        confirmButton = {
                            GlassButton({
                                confirm = false
                                runAction("Key removed.") { connections.remove(provider) }
                            }) { Text("Remove") }
                        },
                        dismissButton = { GlassButton({ confirm = false }) { Text("Cancel") } })
                }
            }
        }
    }
}

@Composable
private fun SecretField(
    value: String, label: String, enabled: Boolean, next: Boolean, change: (String) -> Unit
) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)),
        singleLine = true, enabled = enabled, shape = RoundedCornerShape(14.dp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,
            imeAction = if (next) ImeAction.Next else ImeAction.Done),
        label = { Text(label, fontSize = 14.sp) },
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = lavender, unfocusedBorderColor = Color.Transparent,
            focusedLabelColor = lavender, cursorColor = lavender))
}
