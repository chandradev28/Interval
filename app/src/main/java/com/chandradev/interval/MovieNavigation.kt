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
    Home("Home"), Upcoming("Upcoming"), Search("Search"),
    Shows("TV Shows"), Watchlist("Watchlist"), Watched("Watched"), Favorites("Favorites")
}

private val destinations = listOf(Section.Home, Section.Shows, Section.Watchlist, Section.Search)
private val glass = Brush.linearGradient(listOf(Color(0xfa29292b), Color(0xfa1f1f22)))

@Composable
internal fun MovieNavigation(section: Section, navigate: (Section) -> Unit) {
    val selected = when (section) {
        Section.Watched, Section.Favorites -> 2
        else -> destinations.indexOf(section).coerceAtLeast(0)
    }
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
                Section.Home -> {
                    val roof = Path().apply {
                        moveTo(1.8f, 11.5f)
                        lineTo(12f, 2.7f)
                        lineTo(22.2f, 11.5f)
                    }
                    drawPath(roof, tint, style = stroke)
                    line(2f, 21f, 22f, 21f)
                    for (x in listOf(4.6f, 19.4f)) line(x, 9.5f, x, 21f)
                    drawRoundRect(tint, Offset(10f, 14.5f), Size(4f, 6.5f), style = stroke)
                }
                Section.Shows -> {
                    drawRoundRect(tint, Offset(2f, 4f), Size(20f, 14f), CornerRadius(2.5f), style = stroke)
                    line(8f, 21f, 16f, 21f)
                }
                Section.Watchlist -> {
                    val bookmark = Path().apply {
                        moveTo(4.7f, 21f)
                        lineTo(4.7f, 4f)
                        quadraticBezierTo(4.7f, 2.6f, 6.3f, 2.6f)
                        lineTo(17.7f, 2.6f)
                        quadraticBezierTo(19.3f, 2.6f, 19.3f, 4f)
                        lineTo(19.3f, 21f)
                        lineTo(12f, 16.5f)
                        close()
                    }
                    drawPath(bookmark, tint, style = stroke)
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
