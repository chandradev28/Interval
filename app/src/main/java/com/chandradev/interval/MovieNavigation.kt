package com.chandradev.interval

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Section(val label: String) {
    Movies("Movies"), Upcoming("Upcoming"), Theatres("Theatres"), Search("Search"),
    Shows("TV Shows"), Watchlist("Watchlist"), Watched("Watched"), Favorites("Favorites")
}

private val destinations = listOf(Section.Movies, Section.Upcoming, Section.Theatres, Section.Search)
private val glass = Brush.linearGradient(listOf(Color(0xfa29292b), Color(0xfa1f1f22)))

@Composable
internal fun MovieNavigation(section: Section, navigate: (Section) -> Unit) {
    val selected = destinations.indexOf(section).coerceAtLeast(0)
    BoxWithConstraints(
        Modifier.padding(horizontal = 16.dp, vertical = 0.dp).fillMaxWidth()
            .heightIn(min = 67.dp).clip(CircleShape).background(glass)
            .border(1.dp, Color.White.copy(.065f), CircleShape)
    ) {
        val cell = maxWidth / destinations.size
        val x by animateDpAsState(cell * selected, label = "Active tab")
        Box(Modifier.matchParentSize().offset(x = x)) {
            Box(Modifier.width(cell).fillMaxHeight().padding(3.dp)
                .background(Color.White.copy(.075f), CircleShape))
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            destinations.forEachIndexed { index, item ->
                val active = index == selected
                val opacity by animateFloatAsState(if (active) 1f else .72f, label = "Tab opacity")
                val tint = Color.White.copy(alpha = opacity)
                Column(
                    Modifier.weight(1f).heightIn(min = 67.dp).clip(CircleShape)
                        .selectable(active, role = Role.Tab) { navigate(item) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    TabIcon(item, tint)
                    Spacer(Modifier.height(5.dp))
                    Text(item.label, fontSize = 12.sp, lineHeight = 15.sp,
                        color = tint, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun TabIcon(section: Section, tint: Color) {
    Canvas(Modifier.size(23.dp)) {
        val stroke = Stroke(width = 2.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(size.width / 24f, pivot = Offset.Zero) {
            fun line(x: Float, y: Float, endX: Float, endY: Float) =
                drawLine(tint, Offset(x, y), Offset(endX, endY), stroke.width, StrokeCap.Round)
            when (section) {
                Section.Movies -> {
                    drawRoundRect(tint, Offset(3.5f, 10.5f), Size(17f, 10f), CornerRadius(1.6f), style = stroke)
                    val lid = Path().apply {
                        moveTo(3.5f, 10.5f)
                        lineTo(2.8f, 7.5f)
                        quadraticBezierTo(2.5f, 6.2f, 4f, 5.9f)
                        lineTo(17.6f, 2.7f)
                        quadraticBezierTo(19.1f, 2.4f, 19.4f, 3.8f)
                        lineTo(20.1f, 6.6f)
                        close()
                    }
                    drawPath(lid, tint, style = stroke)
                    line(7f, 5.6f, 10.5f, 8.7f)
                    line(12.6f, 4.2f, 16.1f, 7.4f)
                }
                Section.Upcoming -> {
                    drawRoundRect(tint, Offset(3f, 4f), Size(18f, 16f), CornerRadius(1f), style = stroke)
                    line(3f, 8f, 21f, 8f)
                    line(3f, 16f, 21f, 16f)
                    for (x in listOf(7.5f, 12f, 16.5f)) {
                        line(x, 4f, x, 8f)
                        line(x, 16f, x, 20f)
                    }
                }
                Section.Theatres -> {
                    drawCircle(tint, 9.3f, Offset(11.5f, 11.5f), style = stroke)
                    line(11.5f, 20.8f, 21.5f, 20.8f)
                    for (center in listOf(Offset(11.5f, 6.6f), Offset(6.6f, 11.5f),
                        Offset(16.4f, 11.5f), Offset(11.5f, 16.4f))) {
                        drawCircle(tint, 1.55f, center)
                    }
                }
                Section.Search -> {
                    drawCircle(tint, 7.6f, Offset(10.4f, 10.4f), style = stroke)
                    line(16f, 16f, 21.2f, 21.2f)
                }
                else -> Unit
            }
        }
    }
}
