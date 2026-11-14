package com.arclune.data.repository

import android.content.SharedPreferences
import com.arclune.domain.visualizer.VisualizerMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class SettingsVisualizerMigrationTest {

    private fun prefsWith(storedIndex: Int, schema: Int? = null): SharedPreferences {
        val prefs = Mockito.mock(SharedPreferences::class.java)
        Mockito.`when`(prefs.getInt("visualizer_mode_index", 0)).thenReturn(storedIndex)
        if (schema == null) {
            Mockito.`when`(prefs.getInt("visualizer_mode_schema_version", 1)).thenReturn(1)
        } else {
            Mockito.`when`(prefs.getInt("visualizer_mode_schema_version", 1)).thenReturn(schema)
        }
        val editor = Mockito.mock(SharedPreferences.Editor::class.java)
        Mockito.`when`(prefs.edit()).thenReturn(editor)
        Mockito.`when`(editor.putInt(Mockito.anyString(), Mockito.anyInt())).thenReturn(editor)
        return prefs
    }

    @Test
    fun legacySpectrum_preserved() {
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(prefsWith(0))).isEqualTo(0)
    }

    @Test
    fun legacyWaveform_remappedThreeToOne() {
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(prefsWith(3))).isEqualTo(1)
        assertThat(VisualizerMode.fromIndex(1)).isEqualTo(VisualizerMode.WAVEFORM)
    }

    @Test
    fun legacyObsolete_collapseToSpectrum() {
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(prefsWith(1))).isEqualTo(0)
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(prefsWith(2))).isEqualTo(0)
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(prefsWith(4))).isEqualTo(0)
    }

    @Test
    fun alreadyMigrated_passthrough() {
        val prefs = prefsWith(4, schema = 2) // V2 HALO stays HALO
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(prefs)).isEqualTo(4)
        val wave = prefsWith(1, schema = 2) // V2 WAVEFORM stays WAVEFORM
        assertThat(SettingsRepositoryImpl.readMigratedVisualizerIndex(wave)).isEqualTo(1)
    }

    @Test
    fun migratedResult_alwaysValidMode() {
        for (legacy in -3..8) {
            val migrated = SettingsRepositoryImpl.readMigratedVisualizerIndex(prefsWith(legacy))
            assertThat(migrated).isAtLeast(0)
            assertThat(migrated).isAtMost(4)
            // Never leaves app in invalid visualizer state
            val mode = VisualizerMode.fromIndex(migrated)
            assertThat(mode).isNotNull()
        }
    }
}
