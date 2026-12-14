package com.chandradev.interval

import android.os.Build
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

private val panel = RoundedCornerShape(24.dp)
private val reflection = Brush.linearGradient(listOf(Color.White.copy(.43f), Color.White.copy(.08f),
    Color.White.copy(.04f), Color.White.copy(.23f)))
private val light = Brush.linearGradient(listOf(Color.White.copy(.18f), Color.White.copy(.078f),
    Color.White.copy(.115f)))

internal fun Modifier.glass(shape: Shape = RoundedCornerShape(18.dp), tint: Color = Color.Transparent) =
    clip(shape)
        .background(light, shape)
        .then(if (tint == Color.Transparent) Modifier else Modifier.background(tint, shape))
        .border(1.dp, reflection, shape)

@Composable
internal fun GlassDialog(
    onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)? = null
) {
    Dialog(onDismissRequest = onDismissRequest) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            if (Build.VERSION.SDK_INT >= 31) window?.setBackgroundBlurRadius(48)
            onDispose { if (Build.VERSION.SDK_INT >= 31) window?.setBackgroundBlurRadius(0) }
        }
        Box(Modifier.fillMaxWidth().imePadding().clip(panel).background(ink.copy(.94f), panel).topGlow().glass(panel)) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        ProvideTextStyle(LocalTextStyle.current.copy(fontSize = 21.sp, fontWeight = FontWeight.SemiBold)) {
                            title()
                        }
                    }
                    IconButton(onDismissRequest, Modifier.size(36.dp).glass(CircleShape)) {
                        Icon(Icons.Rounded.Close, "Close", Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { text() }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End)) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

@Composable
internal fun GlassMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(expanded, onDismissRequest, shape = panel, containerColor = Color(0xf2222028),
        tonalElevation = 0.dp, shadowElevation = 16.dp, border = BorderStroke(1.dp, reflection)) {
        Column(Modifier.width(256.dp).padding(horizontal = 7.dp).glass(RoundedCornerShape(17.dp)), content = content)
    }
}

@Composable
internal fun GlassItem(text: @Composable () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { text() }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(17.dp), tint = pink)
    }
}

@Composable
internal fun GlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) {
    Box(modifier.glass(pill).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 42.dp).padding(horizontal = 15.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) Color.White else muted) {
            ProvideTextStyle(LocalTextStyle.current.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)) { content() }
        }
    }
}

@Composable
internal fun GlassSwitch(active: Boolean, change: ((Boolean) -> Unit)? = null, enabled: Boolean = true) {
    val offset by animateDpAsState(if (active) 19.dp else 0.dp, label = "Toggle position")
    val tint by animateColorAsState(if (active) pink.copy(.74f) else Color.White.copy(.06f), label = "Toggle color")
    Box(Modifier.then(if (change != null) Modifier.clip(pill).clickable(enabled = enabled,
        role = Role.Switch) { change(!active) } else Modifier)
        .size(49.dp, 30.dp).glass(pill, tint).padding(4.dp)) {
        Box(Modifier.offset(x = offset).size(22.dp).background(Color.White, CircleShape))
    }
}
