package com.chandradev.interval

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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

internal val LocalPosterGlass = compositionLocalOf { false }
private val actionShape = RoundedCornerShape(30.dp)
internal val actionColor = Color(0xff212121)
private val inActionSheet = staticCompositionLocalOf { false }
internal val glassRim = Brush.linearGradient(listOf(
    Color.White.copy(.52f), Color.White.copy(.10f), Color.White.copy(.06f), Color.White.copy(.29f)))
internal val glassSheen = Brush.verticalGradient(
    0f to Color.White.copy(.20f), .16f to Color.White.copy(.09f),
    .66f to Color.White.copy(.025f), 1f to Color.White.copy(.10f))

@Composable
internal fun Modifier.actionSurface(shape: Shape = RoundedCornerShape(22.dp), base: Color = actionColor,
    source: DockBackdrop? = LocalGlassSource.current): Modifier {
    if (!LocalLiquidGlass.current) return clip(shape).background(base, shape)
    val opacity = when {
        source == null -> .72f
        base.luminance() > .5f -> .65f
        android.os.Build.VERSION.SDK_INT < 31 -> .69f
        else -> .49f
    }
    return clip(shape).liquidLens(source, shape).background(base.copy(alpha = base.alpha * opacity), shape)
        .background(glassSheen, shape).border(1.dp, glassRim, shape)
}

@Composable
internal fun Modifier.glass(shape: Shape = RoundedCornerShape(18.dp), tint: Color = Color.Transparent,
    source: DockBackdrop? = LocalGlassSource.current): Modifier {
    val dark = LocalNight.current || LocalContentColor.current.luminance() > .5f
    val liquid = LocalLiquidGlass.current
    if (LocalPosterGlass.current && !inActionSheet.current) {
        // The shared full-screen artwork is already blurred. Only liquid panes
        // resample that sibling layer for edge refraction.
        val frost = Brush.linearGradient(listOf(Color.White.copy(.17f), Color.White.copy(.085f), Color.White.copy(.13f)))
        return clip(shape).liquidLens(source, shape)
            .background(Color.Black.copy(if (liquid) .16f else .22f))
            .background(if (liquid) glassSheen else frost)
            .background(tint)
            .border(if (liquid) 1.dp else .7.dp, if (liquid) glassRim else Brush.verticalGradient(
                listOf(Color.White.copy(.23f), Color.White.copy(.06f), Color.White.copy(.13f))), shape)
    }
    val base = if (dark) Color(0xff252529) else Color(0xfffdfdff)
    val surface = clip(shape).liquidLens(source, shape)
        .background(if (liquid) base.copy(if (dark) .36f else .66f) else base, shape)
        .background(tint, shape)
    return if (liquid) surface.background(glassSheen, shape).border(1.dp, glassRim, shape)
        else surface.border(1.dp, (if (dark) Color.White else Color.Black).copy(.10f), shape)
}

@Composable
internal fun Modifier.coverBorder(shape: Shape = RectangleShape): Modifier =
    if (LocalCoverBorders.current) border(.75.dp, Color.White.copy(.44f), shape) else this

// Short choices stay attached to the control that opened them. Forms and longer
// content get a scrollable sheet with space for the keyboard and system insets.
@Composable
internal fun ActionMenu(
    expanded: Boolean, onDismissRequest: () -> Unit,
    overlap: Boolean = false, content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest,
        offset = DpOffset(0.dp, if (overlap) (-44).dp else 4.dp),
        shape = actionShape, containerColor = if (LocalLiquidGlass.current) actionColor.copy(.91f) else actionColor,
        tonalElevation = 0.dp, shadowElevation = 12.dp,
        border = BorderStroke(1.dp, Color.White.copy(.10f))) {
        val sheen = if (LocalLiquidGlass.current) Modifier.background(glassSheen, actionShape) else Modifier
        Column(Modifier.width(250.dp).then(sheen).padding(vertical = 1.dp), content = content)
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
        containerColor = if (LocalLiquidGlass.current) actionColor.copy(.87f) else actionColor, contentColor = Color.White, tonalElevation = 0.dp,
        dragHandle = null, scrimColor = Color.Black.copy(.48f)) {
        CompositionLocalProvider(inActionSheet provides true, LocalGlassSource provides null) {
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
    val surface = if (sheet) modifier.actionSurface(pill, Color(0xff343436)) else modifier.glass(pill)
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
    val interaction = if (change == null) Modifier else Modifier.toggleable(
        value = active, enabled = enabled, role = Role.Switch, onValueChange = change)
    Box(interaction.padding(vertical = 8.dp)) { PreferenceSwitch(active, 180) }
}
