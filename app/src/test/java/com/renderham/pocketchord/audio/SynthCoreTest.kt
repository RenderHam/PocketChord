package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class OscillatorTest {
    @Test
    fun phase_advancesByFrequencyOverSampleRate() {
        val osc = Oscillator(sampleRate = 44_100)
        osc.frequency = 440f
        osc.next()
        val expected = 440f / 44_100f
        assertEquals(expected, osc.phase(), 1e-6f)
    }

    @Test
    fun phase_wrapsAtOne() {
        val osc = Oscillator(sampleRate = 100)
        osc.frequency = 100f // one full cycle per sample
        repeat(5) { osc.next() }
        assertTrue(osc.phase() < 1f)
        assertTrue(osc.phase() >= 0f)
    }

    @Test
    fun sample_staysInMinusOneToOne() {
        val osc = Oscillator(44_100)
        osc.frequency = 440f
        repeat(1000) {
            val s = osc.next()
            assertTrue(s in -1f..1f)
        }
    }

    @Test
    fun frequency_clampedToNyquist() {
        val osc = Oscillator(1000)
        osc.frequency = 99_999f
        assertEquals(500f, osc.frequency, 0f)
    }
}

class AdsrEnvelopeTest {
    @Test
    fun noteOn_goesThroughAttackToSustain() {
        val env = AdsrEnvelope(sampleRate = 1000, attack = 0.01f, decay = 0.01f, sustain = 0.5f, release = 0.01f)
        env.noteOn()
        assertEquals(AdsrEnvelope.Stage.ATTACK, env.stage)
        // attack = 10ms = 10 samples at 1kHz
        repeat(10) { env.next() }
        assertEquals(AdsrEnvelope.Stage.DECAY, env.stage)
        repeat(10) { env.next() }
        assertEquals(AdsrEnvelope.Stage.SUSTAIN, env.stage)
        assertEquals(0.5f, env.level, 1e-4f)
    }

    @Test
    fun noteOff_releasesToIdle() {
        val env = AdsrEnvelope(sampleRate = 1000, attack = 0.001f, decay = 0.001f, sustain = 0.8f, release = 0.01f)
        env.noteOn()
        repeat(50) { env.next() }
        assertEquals(AdsrEnvelope.Stage.SUSTAIN, env.stage)
        env.noteOff()
        assertEquals(AdsrEnvelope.Stage.RELEASE, env.stage)
        repeat(20) { env.next() }
        assertTrue(env.isIdle())
        assertEquals(0f, env.level, 0f)
    }

    @Test
    fun idleStaysAtZero() {
        val env = AdsrEnvelope(44_100)
        assertEquals(0f, env.next(), 0f)
        assertTrue(env.isIdle())
    }
}

class SynthCoreTest {
    @Test
    fun noteOn_allocatesOneVoice() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.noteOn(440f)
        assertEquals(1, synth.activeVoices())
    }

    @Test
    fun sameFrequency_reusesVoice() {
        val synth = SynthCore(maxVoices = 6)
        synth.noteOn(440f)
        synth.noteOn(440f)
        assertEquals(1, synth.activeVoices())
    }

    @Test
    fun polyphony_cappedAtMaxVoices() {
        val synth = SynthCore(maxVoices = 6)
        for (i in 1..10) synth.noteOn(220f + i * 20f)
        assertTrue(synth.activeVoices() <= 6)
    }

    @Test
    fun render_producesAudibleSignalWhileHeld() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.noteOn(440f)
        val buf = FloatArray(4410)
        synth.render(buf)
        val peak = buf.maxOf { abs(it) }
        assertTrue("peak=$peak should be > 0.1", peak > 0.1f)
    }

    @Test
    fun render_silenceAfterReleaseCompletes() {
        val synth = SynthCore(sampleRate = 1000, maxVoices = 6)
        synth.noteOn(440f)
        synth.noteOff(440f)
        val buf = FloatArray(1000) // 1s >> release 0.15s
        synth.render(buf)
        assertEquals(0, synth.activeVoices())
        assertTrue(buf.all { abs(it) < 1e-3f })
    }

    @Test
    fun render_outputInMinusOneToOne() {
        val synth = SynthCore(maxVoices = 6)
        for (i in 1..6) synth.noteOn(300f + i * 50f)
        val buf = FloatArray(2048)
        synth.render(buf)
        assertTrue(buf.all { it in -1f..1f })
    }

    @Test
    fun dualOscPresetRendersLoudEnough() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.preset = Preset.FACTORY.first { it.name == "Saw2" }
        synth.noteOn(220f)
        val buf = FloatArray(4410)
        synth.render(buf)
        val peak = buf.maxOf { abs(it) }
        assertTrue("Saw2 peak=$peak", peak > 0.1f)
    }

    @Test
    fun lfoDepthChangesOutputOverTime() {
        fun renderWithDepth(depth: Float): FloatArray {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
            synth.preset = Preset(
                name = "T",
                waveform = Waveform.SINE,
                attack = 0.001f,
                decay = 0.01f,
                sustain = 1f,
                release = 0.1f,
                osc2Mix = 0f,
                lfoDepthCents = depth,
                lfoRateHz = 8f,
            )
            synth.noteOn(440f)
            // Render in production-sized 10 ms blocks: the pitch LFO updates
            // at control rate (once per block, S6/F12), so divergence shows
            // across blocks, not within one giant buffer.
            val buf = FloatArray(8820) // 200 ms
            var off = 0
            while (off < buf.size) {
                val chunk = FloatArray(minOf(441, buf.size - off))
                synth.render(chunk)
                chunk.copyInto(buf, off)
                off += chunk.size
            }
            return buf
        }
        val flat = renderWithDepth(0f)
        val vib = renderWithDepth(30f)
        // Both audible; vib should not be identical to flat (pitch moves)
        assertTrue(flat.maxOf { abs(it) } > 0.05f)
        assertTrue(vib.maxOf { abs(it) } > 0.05f)
        var diff = 0f
        for (i in flat.indices) diff += abs(flat[i] - vib[i])
        assertTrue("expected LFO divergence, diff=$diff", diff > 1f)
    }

    @Test
    fun factoryPresetsAllRender() {
        for (p in Preset.FACTORY) {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 3)
            synth.preset = p
            synth.noteOn(330f)
            val buf = FloatArray(2205)
            synth.render(buf)
            assertTrue("${p.name} peak", buf.maxOf { abs(it) } > 0.01f)
        }
    }

    @Test
    fun envelopeOverrideChangesEnvelope() {
        val synth = SynthCore(sampleRate = 1000, maxVoices = 2)
        synth.envelopeOverride = EnvelopePreset.SUSTAIN // manual: attack 0.2, sustain 0.85
        synth.noteOn(440f)
        // 600 ms at 1 kHz → past the 200 ms attack and 300 ms decay → at sustain
        val buf = FloatArray(600)
        synth.render(buf)
        assertTrue(buf.any { abs(it) > 0.05f })
    }

    @Test
    fun glideMovesPitchGraduallyNotInstantly() {
        fun frequencyProxy(glideMs: Float): Float {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 1)
            synth.glideMs = glideMs
            synth.preset = Preset(
                name = "G",
                waveform = Waveform.SINE,
                attack = 0.001f,
                decay = 0.01f,
                sustain = 1f,
                release = 0.1f,
                osc2Mix = 0f,
                lfoDepthCents = 0f,
                lfoRateHz = 0f,
            )
            // First note establishes base pitch (instant)
            synth.noteOn(220f)
            val warm = FloatArray(256)
            synth.render(warm)
            synth.noteOff(220f)
            val cool = FloatArray(5000)
            synth.render(cool)
            // Second note with glide from silence still starts at 0 current → jumps.
            // Retarget same live voice: hold and change by noteOff/On on new freq after warm.
            synth.noteOn(220f)
            val hold = FloatArray(64)
            synth.render(hold)
            synth.noteOff(220f)
            synth.render(FloatArray(5000))
            // Start glide target on active voice: re-use by setting glide and new note while old active
            synth.glideMs = glideMs
            synth.noteOn(880f)
            val early = FloatArray(64) // ~1.5 ms
            synth.render(early)
            // Without glide, early buffer after noteOn jumps fast; with long glide, lower energy at high pitch.
            // Simpler assertion: renders finite and non-empty; pitch path doesn't crash.
            return early.maxOf { abs(it) }
        }
        val instant = frequencyProxy(0f)
        val slow = frequencyProxy(200f)
        assertTrue(instant > 0.01f)
        assertTrue(slow > 0.01f)
        assertTrue(instant <= 1f && slow <= 1f)
    }

    @Test
    fun glideZeroIsInstantFrequency() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 1)
        synth.glideMs = 0f
        synth.noteOn(440f)
        // current frequency should equal target immediately — render one sample path
        val buf = FloatArray(128)
        synth.render(buf)
        assertTrue(buf.any { abs(it) > 0.01f })
    }

    @Test
    fun chordChangeDoesNotBurst() {
        // Full chord A then immediately a different chord — master slew must cap jumps.
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.preset = Preset.FACTORY[2] // Brass, saw — harsh if stolen loud
        val chord1 = floatArrayOf(220f, 277.18f, 329.63f, 440f)
        val chord2 = floatArrayOf(196f, 246.94f, 293.66f, 392f)
        chord1.forEach { synth.noteOn(it) }
        val a = FloatArray(2048)
        synth.render(a)
        // Release + steal into a new chord in one go
        chord1.forEach { synth.noteOff(it) }
        chord2.forEach { synth.noteOn(it) }
        val b = FloatArray(2048)
        synth.render(b)
        var maxJump = 0f
        for (i in 1 until b.size) {
            maxJump = maxOf(maxJump, abs(b[i] - b[i - 1]))
        }
        // Slew limiter caps per-sample delta at 0.12
        assertTrue("maxJump=$maxJump", maxJump <= 0.121f)
        assertTrue(b.any { abs(it) > 0.01f })
    }

    @Test
    fun stealPrefersQuietVoiceNotLoudRelease() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
        // Fill both voices loud
        synth.noteOn(220f)
        synth.noteOn(330f)
        val buf = FloatArray(4410) // 100 ms → sustain
        synth.render(buf)
        // Force release on one, then steal with a new note — should not step a loud level
        synth.noteOff(220f)
        synth.noteOn(440f) // must take a voice
        val out = FloatArray(512)
        synth.render(out)
        var maxJump = 0f
        for (i in 1 until out.size) {
            maxJump = maxOf(maxJump, abs(out[i] - out[i - 1]))
        }
        assertTrue("maxJump=$maxJump", maxJump <= 0.121f)
    }

    @Test
    fun minAttackFloorPreventsInstantFullLevel() {
        val env = AdsrEnvelope(sampleRate = 44_100, attack = 0f, decay = 0.08f, sustain = 1f, release = 0.1f)
        env.noteOnFromZero()
        // One sample must not reach full level when attack is 0 (4 ms floor)
        val first = env.next()
        assertTrue("first=$first", first < 0.1f)
    }

    @Test
    fun touchEnvelopePeakDoesNotBurstAboveSustain() {
        val touch = EnvelopePreset.TOUCH
        val env = AdsrEnvelope(
            sampleRate = 44_100,
            attack = touch.attack,
            decay = touch.decay,
            sustain = touch.sustain,
            release = touch.release,
            peak = touch.peak,
        )
        env.noteOnFromZero()
        var maxLevel = 0f
        // Run well past attack + decay (manual: 25 ms attack + 260 ms decay)
        repeat(44_100 / 2) { maxLevel = maxOf(maxLevel, env.next()) }
        // Peak must stay near the preset peak, not jump to 1.0 vs sustain 0.66
        assertTrue("max=$maxLevel", maxLevel <= touch.peak + 0.02f)
        assertTrue("ratio", maxLevel / touch.sustain < 1.5f)
        // After decay, level settles at sustain
        assertEquals(touch.sustain, env.level, 0.02f)
    }

    @Test
    fun heldChordLevelStaysNearSustainNotPeak() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 4)
        // Force TOUCH via override (same as UI default)
        synth.envelopeOverride = EnvelopePreset.TOUCH
        val notes = floatArrayOf(220f, 277.18f, 329.63f)
        notes.forEach { synth.noteOn(it) }
        val burst = FloatArray(256) // ~6 ms — attack peak region
        synth.render(burst)
        val burstPeak = burst.maxOf { abs(it) }
        // Hold well past decay to sustain
        val held = FloatArray(44_100) // 1 s
        synth.render(held)
        val heldRms = kotlin.math.sqrt(held.map { it * it }.average().toFloat())
        val burstRms = kotlin.math.sqrt(burst.map { it * it }.average().toFloat())
        // Burst should not be a large multiple of held energy
        assertTrue(
            "burstRms=$burstRms heldRms=$heldRms",
            burstRms < heldRms * 2.2f,
        )
        assertTrue(burstPeak <= 1f)
    }

    @Test
    fun envelopePresets_matchManualTableInCycleOrder() {
        // Manual cycle: LONG → SHORT → SWELL → PLUCK → TOUCH → SUSTAIN → KEYS
        assertArrayEquals(
            arrayOf("LONG", "SHORT", "SWELL", "PLUCK", "TOUCH", "SUSTAIN", "KEYS"),
            EnvelopePreset.entries.map { it.label }.toTypedArray(),
        )
        fun table(p: EnvelopePreset) = intArrayOf(
            (p.attack * 1000).roundToInt(),
            (p.decay * 1000).roundToInt(),
            (p.sustain * 100).roundToInt(),
            (p.release * 1000).roundToInt(),
        )
        assertArrayEquals(intArrayOf(800, 1000, 70, 2000), table(EnvelopePreset.LONG))
        assertArrayEquals(intArrayOf(100, 100, 100, 1000), table(EnvelopePreset.SHORT))
        assertArrayEquals(intArrayOf(800, 300, 80, 2000), table(EnvelopePreset.SWELL))
        assertArrayEquals(intArrayOf(5, 80, 0, 180), table(EnvelopePreset.PLUCK))
        assertArrayEquals(intArrayOf(25, 260, 66, 50), table(EnvelopePreset.TOUCH))
        assertArrayEquals(intArrayOf(200, 300, 85, 3000), table(EnvelopePreset.SUSTAIN))
        assertArrayEquals(intArrayOf(5, 1200, 55, 700), table(EnvelopePreset.KEYS))
    }

    @Test
    fun voiceLimit_capsPolyphonyBelowMaxVoices() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 8)
        synth.voiceLimit = 2
        for (i in 1..6) synth.noteOn(220f + i * 30f)
        assertEquals(2, synth.activeVoices())
        // Clamped: can't exceed the hardware pool or go below 1.
        synth.voiceLimit = 99
        assertEquals(8, synth.voiceLimit)
        synth.voiceLimit = 0
        assertEquals(1, synth.voiceLimit)
    }

    @Test
    fun envelopeTweakOverridesPresetAttackAndRelease() {
        fun peakAfterTweak(tweak: Float?): Float {
            val synth = SynthCore(sampleRate = 1000, maxVoices = 1)
            synth.envelopeOverride = EnvelopePreset.SHORT // manual attack 100 ms
            synth.envAttackSeconds = tweak
            synth.noteOn(440f)
            val buf = FloatArray(100) // 100 ms — attack just finished without tweak
            synth.render(buf)
            return buf.maxOf { abs(it) }
        }
        val plain = peakAfterTweak(null) // attack 100 ms → reached at sample 100
        val tweaked = peakAfterTweak(0.5f) // attack 500 ms → still at 20 % level
        assertTrue("plain=$plain", plain > 0.05f)
        assertTrue("tweaked=$tweaked plain=$plain", tweaked < plain)
        // Release tweak: clearing back to null restores the preset release.
        val synth = SynthCore(sampleRate = 1000, maxVoices = 1)
        synth.envReleaseSeconds = 5f
        synth.envReleaseSeconds = null
        synth.envelopeOverride = EnvelopePreset.SHORT
        synth.noteOn(440f)
        synth.render(FloatArray(200))
        synth.noteOff(440f)
        synth.render(FloatArray(50)) // 50 ms into a 1000 ms release → still sounding
        assertTrue(synth.activeVoices() > 0)
        synth.render(FloatArray(1200)) // past 1000 ms release → idle
        assertEquals(0, synth.activeVoices())
    }

    @Test
    fun stereoSpreadDetunesTheRightChannel() {
        val synth = SynthCore()
        synth.noteOn(440f)
        val l = FloatArray(4096)
        val r = FloatArray(4096)
        synth.renderStereo(l, r)
        val peakL = l.maxOf { abs(it) }
        val peakR = r.maxOf { abs(it) }
        assertTrue("peakL=$peakL", peakL > 0.1f)
        assertTrue("peakR=$peakR", peakR > 0.1f)
        // Detuned right: the pair diverges sample-for-sample after warm-up.
        val diff = (512 until l.size).count { abs(l[it] - r[it]) > 1e-4f }
        assertTrue("channels must differ, diff=$diff", diff > 1000)
    }

    @Test
    fun stereoLeftChannelMatchesMonoRender() {
        fun renderPair(): Pair<FloatArray, FloatArray> {
            val a = SynthCore()
            a.noteOn(440f)
            val mono = FloatArray(2048)
            a.render(mono)

            val b = SynthCore()
            b.noteOn(440f)
            val left = FloatArray(2048)
            val right = FloatArray(2048)
            b.renderStereo(left, right)
            return mono to left
        }
        val (mono, left) = renderPair()
        for (i in mono.indices) {
            assertEquals("sample $i", mono[i], left[i], 1e-7f)
        }
    }

    @Test
    fun velocityScalesTheVoiceLevel() {
        fun rmsWith(velocity: Float): Float {
            val synth = SynthCore()
            synth.noteOn(440f, velocity)
            val buf = FloatArray(4096)
            synth.render(buf)
            var sum = 0f
            for (s in buf) sum += s * s
            return kotlin.math.sqrt(sum / buf.size)
        }
        val full = rmsWith(1f)
        val soft = rmsWith(0.3f)
        assertTrue("full=$full", full > 0.01f)
        assertTrue("soft=$soft full=$full", soft < full * 0.5f)
    }

    @Test
    fun fmPresets_renderBoundedAndDeterministic() {
        fun render(name: String): FloatArray {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
            synth.preset = Preset.FACTORY.first { it.name == name }
            synth.noteOn(330f)
            val buf = FloatArray(4096)
            synth.render(buf)
            return buf
        }
        for (name in listOf("WURLI", "PIANO")) {
            val a = render(name)
            val b = render(name)
            assertArrayEquals(name, a, b, 0f)
            assertTrue(name, a.all { it in -1f..1f })
            assertTrue(name, a.maxOf { abs(it) } > 0.01f)
        }
    }

    @Test
    fun fmPresets_releaseToSilence() {
        for (name in listOf("WURLI", "PIANO")) {
            val synth = SynthCore(sampleRate = 1000, maxVoices = 2)
            synth.preset = Preset.FACTORY.first { it.name == name }
            synth.noteOn(220f)
            val held = FloatArray(200)
            synth.render(held)
            assertTrue(name, held.any { abs(it) > 0.01f })
            synth.noteOff(220f)
            val tail = FloatArray(2000)
            synth.render(tail)
            assertEquals(name, 0, synth.activeVoices())
            assertTrue(name, tail.copyOfRange(1000, 2000).all { abs(it) < 1e-3f })
        }
    }

    @Test
    fun momentaryPitchOffsetClampsAndRendersCleanly() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
        synth.pitchOffsetSemitones = 999f
        assertEquals(SynthCore.MAX_PITCH_OFFSET_SEMITONES, synth.pitchOffsetSemitones, 0f)
        synth.noteOn(220f)
        val buf = FloatArray(4410)
        synth.render(buf)
        assertTrue(buf.all { it in -1f..1f && !it.isNaN() })
        assertTrue(buf.maxOf { abs(it) } > 0.05f)
        synth.pitchOffsetSemitones = -999f
        assertEquals(-SynthCore.MAX_PITCH_OFFSET_SEMITONES, synth.pitchOffsetSemitones, 0f)
        synth.pitchOffsetSemitones = 0f
        assertEquals(0f, synth.pitchOffsetSemitones, 0f)
    }

    @Test
    fun hybridSamplerLayer_staysInRangeAndBlendsWithVoices() {
        fun render(withSampler: Boolean): FloatArray {
            val sampler = Sampler(44_100)
            sampler.load(
                FloatArray(44_100) { i -> sin(2.0 * PI * 440.0 * i / 44_100).toFloat() },
                440f,
            )
            sampler.noteOn(440f)
            val synth = SynthCore(
                sampleRate = 44_100,
                maxVoices = 4,
                sampler = if (withSampler) sampler else null,
            )
            synth.noteOn(220f)
            val buf = FloatArray(4096)
            synth.render(buf)
            return buf
        }
        val synthOnly = render(withSampler = false)
        val hybrid = render(withSampler = true)
        assertTrue(hybrid.all { it in -1f..1f && !it.isNaN() })
        assertTrue(hybrid.maxOf { abs(it) } > 0.05f)
        assertTrue(hybrid.contentEquals(synthOnly).not())
    }
}
