package com.chandradev.interval

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpOffset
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

private val actionShape = RoundedCornerShape(30.dp)
internal val actionColor = Color(0xff212121)
internal fun Modifier.actionSurface(shape: Shape = RoundedCornerShape(22.dp)) =
    clip(shape).background(actionColor)

private val inActionSheet = staticCompositionLocalOf { false }
private val reflection = Brush.linearGradient(listOf(Color.White.copy(.43f), Color.White.copy(.08f),
    Color.White.copy(.04f), Color.White.copy(.23f)))
private val light = Brush.linearGradient(listOf(Color.White.copy(.18f), Color.White.copy(.078f),
    Color.White.copy(.115f)))

internal fun Modifier.glass(shape: Shape = RoundedCornerShape(18.dp), tint: Color = Color.Transparent) =
    clip(shape)
        .background(light, shape)
        .then(if (tint == Color.Transparent) Modifier else Modifier.background(tint, shape))
        .border(1.dp, reflection, shape)

// Short choices stay attached to the control that opened them. Forms and longer
// content get a scrollable sheet with space for the keyboard and system insets.
@Composable
internal fun ActionMenu(
    expanded: Boolean, onDismissRequest: () -> Unit,
    overlap: Boolean = false, content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest,
        offset = DpOffset(0.dp, if (overlap) (-44).dp else 4.dp),
        shape = actionShape, containerColor = actionColor,
        tonalElevation = 0.dp, shadowElevation = 12.dp,
        border = BorderStroke(1.dp, Color.White.copy(.10f))) {
        Column(Modifier.width(250.dp).padding(vertical = 1.dp), content = content)
    }
}

@Composable
internal fun ActionItem(
    icon: ImageVector, label: String, selected: Boolean = false,
    destructive: Boolean = false, onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 44.dp).padding(start = 28.dp, end = 20.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = sun)
        Text(label, Modifier.weight(1f), color = if (destructive) Color(0xffff676c) else Color.White,
            fontSize = 17.sp, lineHeight = 21.sp)
        if (selected) Icon(Icons.Rounded.Check, "Selected", Modifier.size(18.dp), tint = sun)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionSheet(
    onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)? = null
) {
    ModalBottomSheet(onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = actionColor, contentColor = Color.White, tonalElevation = 0.dp,
        dragHandle = null, scrimColor = Color.Black.copy(.48f)) {
        CompositionLocalProvider(inActionSheet provides true) {
            Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        ProvideTextStyle(LocalTextStyle.current.copy(fontSize = 21.sp, fontWeight = FontWeight.SemiBold)) {
                            title()
                        }
                    }
                    IconButton(onDismissRequest, Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, "Close", Modifier.size(23.dp), tint = sun)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) { text() }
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
internal fun GlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) {
    val sheet = inActionSheet.current
    val surface = if (sheet) modifier.clip(pill).background(Color(0xff343436)) else modifier.glass(pill)
    Box(surface.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 42.dp).padding(horizontal = 15.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        val tint = when {
            !enabled -> muted
            sheet -> sun
            else -> LocalContentColor.current
        }
        CompositionLocalProvider(LocalContentColor provides tint) {
            ProvideTextStyle(LocalTextStyle.current.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)) { content() }
        }
    }
}

@Composable
internal fun GlassSwitch(active: Boolean, change: ((Boolean) -> Unit)? = null, enabled: Boolean = true) {
    val offset by animateDpAsState(if (active) 19.dp else 0.dp, label = "Toggle position")
    val tint by animateColorAsState(if (active) sun else Color(0xff424245), label = "Toggle color")
    Box(Modifier.then(if (change != null) Modifier.clip(pill).clickable(enabled = enabled,
        role = Role.Switch) { change(!active) } else Modifier)
        .size(49.dp, 30.dp).background(tint, pill).padding(4.dp)) {
        Box(Modifier.offset(x = offset).size(22.dp).background(Color.White, CircleShape))
    }
}
