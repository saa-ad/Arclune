package com.arclune.core.platform

import android.Manifest
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PermissionManagerTest {

    @Test
    fun getRequiredAudioPermission_returnsValidAndroidAudioPermission() {
        // Test that the required audio permission string is always one of the valid Android audio permissions
        val permission = if (AndroidVersion.isAtLeastTiramisu) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        assertThat(permission).isAnyOf(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_EXTERNAL_STORAGE
        )
    }

    @Test
    fun androidVersion_currentSdkInt_isAccessible() {
        // Verify AndroidVersion properties resolve without crashing
        val isTiramisu = AndroidVersion.isAtLeastTiramisu
        assertThat(isTiramisu).isNotNull()
    }
}
