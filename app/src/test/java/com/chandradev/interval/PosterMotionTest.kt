package com.chandradev.interval

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class PosterMotionTest {
    @Test fun pullEasesAtTheLimitAndNeverMovesAboveTheRestingEdge() {
        val first = resistedPull(0f, 50f, 100f)
        val second = resistedPull(first, 50f, 100f)
        assertTrue(second > first && second - first < first)
        assertEquals(100f, resistedPull(first, 5000f, 100f), .01f)
        assertEquals(0f, resistedPull(first, -5000f, 100f), .01f)
    }

    @Test fun transitionStartsAtTheActualCardAndEndsAtFullScreen() {
        for (origin in listOf(Rect(33f, 620f, 255f, 953f), Rect(40f, 210f, 1040f, 640f),
            Rect(-12f, -100f, 810f, 1500f), Rect(100f, 120f, 180f, 260f))) {
            for ((w, h) in listOf(1080f to 2400f, 1920f to 1080f)) {
                val first = cardFrame(origin, w, h, 0f)
                assertEquals(origin.center.x, first.x + w / 2f, .01f)
                assertEquals(origin.center.y, first.y + h / 2f, .01f)
                assertEquals(origin.width, (w - 2f * first.insetX) * first.scale, .01f)
                assertEquals(origin.height, (h - 2f * first.insetY) * first.scale, .01f)
                assertEquals(CardFrame(1f, 0f, 0f, 0f, 0f), cardFrame(origin,w,h,1f))
                for (step in 0..20) {
                    val t = step / 20f
                    val frame = cardFrame(origin,w,h,t)
                    assertEquals(origin.width * (1f-t) + w*t, (w - 2f * frame.insetX)*frame.scale, .01f)
                    assertEquals(origin.height * (1f-t) + h*t, (h - 2f * frame.insetY)*frame.scale, .01f)
                }
            }
        }
    }

    @Test fun missingBoundsOrViewportNeverProducesAnInvalidLayer() {
        val normal = CardFrame(1f, 0f, 0f, 0f, 0f)
        assertEquals(normal, cardFrame(Rect.Zero, 600f, 1100f, .5f))
        assertEquals(normal, cardFrame(Rect(5f, 10f, 70f, 120f), 0f, 0f, .5f))
    }
}
