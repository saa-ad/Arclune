package com.arclune.data.visualizer

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.arclune.domain.visualizer.VisualizerState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@UnstableApi
class PcmVisualizerControllerV2Test {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var controller: PcmVisualizerController

    @Before
    fun setUp() {
        controller = PcmVisualizerController(testDispatcher, testDispatcher)
    }

    private fun sineBuffer(
        frequencyHz: Float,
        frames: Int = 512,
        amplitude: Short = 20000,
        channels: Int = 2
    ): ByteBuffer {
        val buffer = ByteBuffer.allocate(frames * 2 * channels).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val angle = 2.0 * Math.PI * frequencyHz * i / 44100.0
            val sample = (Math.sin(angle) * amplitude).toInt().toShort()
            buffer.putShort(sample)
            if (channels >= 2) buffer.putShort(sample)
        }
        buffer.flip()
        return buffer
    }

    @Test
    fun handleBuffer_publishesWaveformShapeNotSingleAmplitude() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        controller.handleBuffer(sineBuffer(440f))

        val wave = controller.visualizerState.value.waveform
        assertThat(wave).hasLength(VisualizerState.WAVEFORM_SIZE)
        // Genuine sine: both polarities present, not a flat DC line.
        assertThat(wave.any { it > 0.05f }).isTrue()
        assertThat(wave.any { it < -0.05f }).isTrue()
        // Not collapsed to a single repeated amplitude value.
        assertThat(wave.toSet().size).isGreaterThan(8)
        assertThat(wave.all { it in -1f..1f }).isTrue()
    }

    @Test
    fun handleBuffer_publishesEnergiesAndTransient() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        controller.handleBuffer(sineBuffer(55f, amplitude = 24000)) // bass sine

        val state = controller.visualizerState.value
        assertThat(state.bassEnergy).isGreaterThan(state.trebleEnergy)
        assertThat(state.overallEnergy).isGreaterThan(0.02f)
        assertThat(state.frameSeq).isEqualTo(1L)
        assertThat(state.isActive).isTrue()
    }

    @Test
    fun handleBuffer_frameSeqIncrementsPerFrame() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        controller.handleBuffer(sineBuffer(440f))
        val first = controller.visualizerState.value.frameSeq
        // Bypass nanoTime throttle deterministically
        Thread.sleep(20)
        controller.handleBuffer(sineBuffer(880f))
        val second = controller.visualizerState.value.frameSeq
        assertThat(second).isGreaterThan(first)
    }

    @Test
    fun onSeek_clearsWaveformBandsAndSequence() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        controller.handleBuffer(sineBuffer(440f))
        assertThat(controller.visualizerState.value.bands.any { it > 0.05f }).isTrue()

        controller.onSeek()

        val cleared = controller.visualizerState.value
        assertThat(cleared.bands.all { it == 0f }).isTrue()
        assertThat(cleared.waveform.all { it == 0f }).isTrue()
        assertThat(cleared.frameSeq).isEqualTo(0L)
        assertThat(cleared.transientBoost).isWithin(0.001f).of(0f)
    }

    @Test
    fun onTrackChanged_clearsStalePcmAcrossTracks() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        controller.handleBuffer(sineBuffer(440f))
        assertThat(controller.visualizerState.value.waveform.any { it != 0f }).isTrue()

        controller.onTrackChanged()

        val cleared = controller.visualizerState.value
        assertThat(cleared.bands.all { it == 0f }).isTrue()
        assertThat(cleared.waveform.all { it == 0f }).isTrue()
        assertThat(cleared.frameSeq).isEqualTo(0L)

        // New track starts fresh — no ghost of the old sine.
        Thread.sleep(20)
        controller.handleBuffer(sineBuffer(1200f))
        assertThat(controller.visualizerState.value.frameSeq).isEqualTo(1L)
    }

    @Test
    fun pauseResume_resetsThrottleForImmediateResponse() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        controller.handleBuffer(sineBuffer(440f))
        controller.setPlaying(false)
        assertThat(controller.visualizerState.value.isActive).isFalse()
        controller.setPlaying(true)
        // Immediate buffer after resume must publish (no throttle stall).
        controller.handleBuffer(sineBuffer(660f))
        assertThat(controller.visualizerState.value.isActive).isTrue()
        assertThat(controller.visualizerState.value.bands.any { it > 0.02f }).isTrue()
    }

    @Test
    fun waveform_neverStaleAfterSilenceThenTone() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        // Silence first
        val silence = ByteBuffer.allocate(512 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(512) { silence.putShort(0); silence.putShort(0) }
        silence.flip()
        controller.handleBuffer(silence)
        Thread.sleep(20)
        controller.handleBuffer(sineBuffer(440f))
        val wave = controller.visualizerState.value.waveform
        assertThat(wave.any { kotlin.math.abs(it) > 0.05f }).isTrue()
    }

    @Test
    fun stateRemainsBounded_noUnboundedHistory() {
        controller.setPlaying(true)
        controller.flush(44100, 2, C.ENCODING_PCM_16BIT)
        repeat(30) { i ->
            Thread.sleep(17)
            controller.handleBuffer(sineBuffer((200 + i * 10).toFloat()))
            val s = controller.visualizerState.value
            assertThat(s.bands).hasLength(24)
            assertThat(s.waveform).hasLength(VisualizerState.WAVEFORM_SIZE)
        }
        // Controller holds no list that grows with frame count; seq is the only counter.
        assertThat(controller.visualizerState.value.frameSeq).isAtMost(30L)
    }
}
