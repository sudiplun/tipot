package com.sudiplun.notes.core

expect object ImageThumbnails {
    fun create(bytes: ByteArray, maxSize: Int = 200): ByteArray?
}
