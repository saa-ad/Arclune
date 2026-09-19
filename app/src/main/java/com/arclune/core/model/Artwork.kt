package com.arclune.core.model

import android.net.Uri

sealed interface Artwork {
    data class FromUri(val uri: Uri) : Artwork
    data class FromByteArray(val data: ByteArray) : Artwork {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as FromByteArray
            return data.contentEquals(other.data)
        }

        override fun hashCode(): Int = data.contentHashCode()
    }
    data class FromResource(val resId: Int) : Artwork
    data object None : Artwork
}
