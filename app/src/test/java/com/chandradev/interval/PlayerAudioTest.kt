package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class PlayerAudioTest {
    @Test fun audioClockHandlesUnknownPositionAndBothDirections() {
        assertEquals(Long.MIN_VALUE, AudioMix(50).positionUs(Long.MIN_VALUE))
        assertEquals(1050000L, AudioMix(50).positionUs(1000000L))
        assertEquals(950000L, AudioMix(-50).positionUs(1000000L))
        assertEquals(0L, AudioMix(-50).positionUs(1000L))
    }
    @Test fun neutralAudioAndGainClamping() {
        assertEquals(1000, AudioMix().sample(1000, .2))
        assertEquals(1995, AudioMix(db = 6).sample(1000, .2))
        assertEquals(-32768, AudioMix(db = 12).sample(-25000, 1.0))
        assertEquals(32767, AudioMix(db = 12).sample(25000, 1.0))
    }
    @Test fun nightPresetsReduceDynamicRangeWithoutChangingPolarity() {
        for (mode in 1..3) {
            val mix = AudioMix(night = mode)
            val prev = AudioMix(night = mode - 1)
            assertTrue(mix.sample(1000,.03) > prev.sample(1000,.03))
            assertTrue(mix.sample(31000,.95) < prev.sample(31000,.95))
            assertEquals(-mix.sample(800,.2), mix.sample(-800,.2))
        }
    }
}