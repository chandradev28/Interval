package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MovieHeader(
    section: Section, onProfile: () -> Unit, back: () -> Unit
) {
    Column(Modifier.fillMaxWidth()
        .padding(top = maxOf(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding()))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(back, Modifier.padding(horizontal = 8.dp).size(38.dp).glass(CircleShape)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(22.dp))
            }
            Text(section.label, Modifier.weight(1f).padding(start = 5.dp), fontSize = 20.sp,
                lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = Color(0xffededee))
            Box(Modifier.padding(end = 5.dp)) {
                IconButton(onProfile) {
                    Box(Modifier.size(36.dp).clip(CircleShape)
                        .background(Brush.sweepGradient(listOf(Color(0xffed9db4), Color(0xff9785b9),
                            Color(0xffed9db4), Color(0xff99688d), Color(0xff9389d0))), CircleShape)
                        .padding(2.dp).background(Color(0xfff1ddee), CircleShape)) {
                        Icon(Icons.Rounded.Person, "Profile and settings", Modifier.size(32.dp).offset(y = 3.dp),
                            tint = Color(0xff1e1e21))
                    }
                }
            }
        }
    }
}

@Composable
internal fun FilterPill(label: String, active: Boolean, filters: Boolean = false, click: () -> Unit) {
    Row(Modifier.glass(pill, if (active) Color.White.copy(.92f) else Color.Transparent).clickable(onClick = click)
        .heightIn(min = 37.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val tint = if (active) ink else Color.White
        if (filters) {
            Icon(Icons.Rounded.Tune, null, Modifier.size(12.dp), tint = tint)
            Spacer(Modifier.width(4.dp))
        }
        Text(label, fontSize = 13.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, color = tint)
        if (filters) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp), tint = tint)
        }
    }
}
