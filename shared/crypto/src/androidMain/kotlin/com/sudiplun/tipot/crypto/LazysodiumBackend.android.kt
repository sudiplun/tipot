package com.sudiplun.tipot.crypto

import com.goterl.lazysodium.SodiumAndroid

actual fun createSodiumBackend(): SodiumBackend =
    LazysodiumBackend(SodiumAndroid().also { it.sodium_init() })
