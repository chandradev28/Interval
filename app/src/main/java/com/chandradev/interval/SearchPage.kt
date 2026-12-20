package com.chandradev.interval

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun Modifier.topGlow() = drawBehind {
    drawRect(Brush.verticalGradient(listOf(Color(0xff14141c), ink, Color(0xff100e15))))
    drawRect(Brush.radialGradient(listOf(Color(0x80425975), Color.Transparent),
        center = Offset(size.width * .82f, size.height * .05f), radius = size.width * .86f))
    drawRect(Brush.radialGradient(listOf(Color(0x594d365b), Color.Transparent),
        center = Offset(size.width * .55f, size.height * .77f), radius = size.width))
    drawRect(Brush.radialGradient(listOf(Color(0x66a7424b), Color.Transparent),
        center = Offset(-size.width * .1f, size.height * .37f), radius = size.width * .9f))
}

@Composable
internal fun PageHeader(label: String, back: () -> Unit) {
    Spacer(Modifier.height(maxOf(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding())))
    Row(Modifier.fillMaxWidth().height(58.dp).padding(start = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(back, Modifier.padding(end = 12.dp).size(40.dp).actionSurface(CircleShape)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(23.dp), tint = Color.White) }
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun GlassSearchField(query: String, hint: String, modifier: Modifier, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val accent by animateColorAsState(if (focused) sun else Color.White, label = "Search accent")
    val tint by animateColorAsState(if (focused) Color(0xff2b2b2d) else charcoal,
        label = "Search surface")
    BasicTextField(query, change, singleLine = true,
        textStyle = TextStyle(fontSize = 15.sp, fontFamily = LocalTextStyle.current.fontFamily, color = Color.White),
        cursorBrush = SolidColor(sun),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .actionSurface(pill, tint).border(1.dp, Color.White.copy(.10f), pill).heightIn(min = 46.dp),
        decorationBox = { input ->
            Row(Modifier.padding(start = 13.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint = accent)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(hint, color = muted, fontSize = 15.sp, maxLines = 1)
                    input()
                }
                if (query.isNotEmpty()) IconButton({ change("") }, Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Close, "Clear search", Modifier.size(24.dp)
                        .background(Color.White.copy(.14f), CircleShape).padding(4.dp))
                }
            }
        })
}
