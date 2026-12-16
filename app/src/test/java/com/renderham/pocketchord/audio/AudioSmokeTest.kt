package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioSmokeTest {
    @Test
    fun sampleRate_is44100() {
        assertEquals(44_100, AudioPlaceholder.SAMPLE_RATE)
    }
}
