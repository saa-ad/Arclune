package com.arclune.data.media

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.arclune.core.platform.PermissionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Emits change signals whenever the device MediaStore audio collection updates.
 */
interface MediaStoreObserver {
    fun observeAudioChanges(): Flow<Unit>
}

/**
 * Lightweight, permission-guarded [ContentObserver] backed by [MediaStore.Audio.Media.EXTERNAL_CONTENT_URI].
 *
 * Registration lives strictly within active Flow collection and unregisters cleanly inside
 * [awaitClose] so zero background work or observer leaks outlive subscribers.
 */
@Singleton
class MediaStoreContentObserver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionManager: PermissionManager
) : MediaStoreObserver {

    override fun observeAudioChanges(): Flow<Unit> = callbackFlow {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (permissionManager.hasAudioPermission()) {
                    trySend(Unit)
                }
            }
        }

        var registered = false
        try {
            resolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            registered = true
        } catch (_: SecurityException) {
            // Safely ignore observer registration failure on restricted profiles.
        } catch (_: Exception) {
            // Safely ignore unexpected resolver errors.
        }

        awaitClose {
            if (registered) {
                try {
                    resolver.unregisterContentObserver(observer)
                } catch (_: Exception) {
                    // Ignore teardown errors when ContentResolver is no longer active.
                }
            }
        }
    }.buffer(Channel.CONFLATED)
}
