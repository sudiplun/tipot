package com.sudiplun.notes.crypto

import com.goterl.lazysodium.SodiumJava

actual fun createSodiumBackend(): SodiumBackend =
    LazysodiumBackend(SodiumJava().also { it.sodium_init() })
