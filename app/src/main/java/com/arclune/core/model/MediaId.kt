package com.arclune.core.model

@JvmInline
value class MediaId(val value: String) {
    init {
        require(value.isNotBlank()) { "MediaId cannot be blank" }
    }

    override fun toString(): String = value
}
