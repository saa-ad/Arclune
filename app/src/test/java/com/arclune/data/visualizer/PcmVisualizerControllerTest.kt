package com.arclune.data.visualizer

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
class PcmVisualizerControllerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var controller: PcmVisualizerController

    @Before
    fun setUp() {
        controller = PcmVisualizerController(testDispatcher, testDispatcher)
    }

    private fun generateSinePcmBuffer(
        frequencyHz: Float,
        sampleRate: Int = 44100,
        frames: Int = 512,
        amplitude: Short = 20000,
        channels: Int = 2
    ): ByteBuffer {
        val bytesPerFrame = 2 * channels
        val buffer = ByteBuffer.allocate(frames * bytesPerFrame).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val angle = 2.0 * Math.PI * frequencyHz * i / sampleRate
            val sample = (Math.sin(angle) * amplitude).toInt().toShort()
            buffer.putShort(sample)
            if (channels >= 2) {
                buffer.putShort(sample)
            }
        }
        buffer.flip()
        return buffer
    }

    @Test
    fun handleBuffer_whenNotPlaying_doesNotUpdateBands() {
        controller.setPlaying(false)
        val pcm = generateSinePcmBuffer(frequencyHz = 440f)

        controller.handleBuffer(pcm)

        val bands = controller.visualizerState.value.bands
        assertThat(bands.all { it == 0f }).isTrue()
    }

    @Test
    fun handleBuffer_withAudioSignal_producesNonZeroBands() {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_16BIT)

        // 440 Hz sine wave (musical note A4)
        val pcm = generateSinePcmBuffer(frequencyHz = 440f)
        controller.handleBuffer(pcm)

        val bands = controller.visualizerState.value.bands
        assertThat(bands.size).isEqualTo(24)
        // Some bands must be energized
        assertThat(bands.any { it > 0.05f }).isTrue()
        assertThat(controller.visualizerState.value.isActive).isTrue()
    }

    @Test
    fun handleBuffer_withSilence_producesNearZeroBands() {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_16BIT)

        val silenceBuffer = ByteBuffer.allocate(512 * 4).order(ByteOrder.LITTLE_ENDIAN)
        silenceBuffer.flip()

        controller.handleBuffer(silenceBuffer)

        val bands = controller.visualizerState.value.bands
        assertThat(bands.all { it <= 0.02f }).isTrue()
    }

    @Test
    fun handleBuffer_withFloatPcm_processesCorrectly() {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_FLOAT)

        val buffer = ByteBuffer.allocate(512 * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 512) {
            val angle = 2.0 * Math.PI * 1000.0 * i / 44100.0
            val sample = Math.sin(angle).toFloat() * 0.8f
            buffer.putFloat(sample)
            buffer.putFloat(sample)
        }
        buffer.flip()

        controller.handleBuffer(buffer)

        val bands = controller.visualizerState.value.bands
        assertThat(bands.any { it > 0.05f }).isTrue()
    }

    @Test
    fun pause_triggersSmoothDecay() = testScope.runTest {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_16BIT)

        val pcm = generateSinePcmBuffer(frequencyHz = 440f)
        controller.handleBuffer(pcm)

        val initialPeak = controller.visualizerState.value.bands.maxOrNull() ?: 0f
        assertThat(initialPeak).isGreaterThan(0.05f)

        controller.setPlaying(false)
        assertThat(controller.visualizerState.value.isActive).isFalse()

        // Advance decay coroutine to complete decay
        testDispatcher.scheduler.advanceTimeBy(1000L)

        // After decay completes, bands should settle to zero
        val settledBands = controller.visualizerState.value.bands
        assertThat(settledBands.all { it == 0f }).isTrue()
    }

    @Test
    fun onTrackChanged_immediatelyClearsBands() {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_16BIT)

        val pcm = generateSinePcmBuffer(frequencyHz = 440f)
        controller.handleBuffer(pcm)
        assertThat(controller.visualizerState.value.bands.any { it > 0.05f }).isTrue()

        controller.onTrackChanged()

        val bands = controller.visualizerState.value.bands
        assertThat(bands.all { it == 0f }).isTrue()
    }

    @Test
    fun handleBuffer_withEmptyOrCorruptedBuffer_doesNotCrash() {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_16BIT)

        // Empty buffer
        val emptyBuffer = ByteBuffer.allocate(0)
        controller.handleBuffer(emptyBuffer)

        // Tiny buffer (1 byte, insufficient for 16-bit stereo frame)
        val tinyBuffer = ByteBuffer.allocate(1)
        tinyBuffer.put(0xFF.toByte()).flip()
        controller.handleBuffer(tinyBuffer)

        // Buffer limit mismatch
        val malformedBuffer = ByteBuffer.allocate(10)
        malformedBuffer.position(8)
        controller.handleBuffer(malformedBuffer)

        // State remains valid and uncorrupted
        assertThat(controller.visualizerState.value.bands.size).isEqualTo(24)
    }

    @Test
    fun rapidTrackChanges_doNotLeakOrCrash() {
        for (i in 0 until 50) {
            controller.setPlaying(true)
            val pcm = generateSinePcmBuffer(frequencyHz = (200 + i * 20).toFloat())
            controller.handleBuffer(pcm)
            controller.onTrackChanged()
            controller.setPlaying(false)
        }
        assertThat(controller.visualizerState.value.bands.all { it == 0f }).isTrue()
    }

    @Test
    fun setSensitivity_scalesOutputProperly() {
        controller.setPlaying(true)
        controller.flush(sampleRateHz = 44100, channelCount = 2, encoding = C.ENCODING_PCM_16BIT)

        controller.setSensitivity(0.5f)
        val pcm1 = generateSinePcmBuffer(frequencyHz = 440f, amplitude = 10000)
        controller.handleBuffer(pcm1)
        val lowSensPeak = controller.visualizerState.value.bands.maxOrNull() ?: 0f

        controller.onTrackChanged()

        // Wait interval to allow next frame
        Thread.sleep(20)
        controller.setSensitivity(2.0f)
        val pcm2 = generateSinePcmBuffer(frequencyHz = 440f, amplitude = 10000)
        controller.handleBuffer(pcm2)
        val highSensPeak = controller.visualizerState.value.bands.maxOrNull() ?: 0f

        assertThat(highSensPeak).isGreaterThan(lowSensPeak)
    }

    @Test
    fun release_resetsController() {
        controller.setPlaying(true)
        val pcm = generateSinePcmBuffer(frequencyHz = 440f)
        controller.handleBuffer(pcm)

        controller.release()

        assertThat(controller.visualizerState.value.isActive).isFalse()
        assertThat(controller.visualizerState.value.bands.all { it == 0f }).isTrue()
    }
}
