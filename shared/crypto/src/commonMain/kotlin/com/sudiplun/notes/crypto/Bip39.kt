package com.sudiplun.notes.crypto

/**
 * BIP39 mnemonic encoding compatible with Dart's `bip39` package as used by
 * Note Safe: 32-byte access keys are shown as 24 English words. The mnemonic is
 * only an encoding of the raw key — no PBKDF2 seed derivation is used.
 */
object Bip39 {
    private val index: Map<String, Int> = BIP39_ENGLISH.withIndex().associate { it.value to it.index }

    fun entropyToMnemonic(entropy: ByteArray): String {
        require(entropy.size in setOf(16, 20, 24, 28, 32)) {
            "entropy must be 16, 20, 24, 28 or 32 bytes, was ${entropy.size}"
        }
        val checksumBits = entropy.size * 8 / 32
        val hash = Sha256.hash(entropy)
        val bits = StringBuilder(entropy.size * 8 + checksumBits)
        for (b in entropy) bits.append(b.toUByte().toString(2).padStart(8, '0'))
        val hashBits = StringBuilder()
        for (b in hash) hashBits.append(b.toUByte().toString(2).padStart(8, '0'))
        bits.append(hashBits.substring(0, checksumBits))

        val words = mutableListOf<String>()
        var i = 0
        while (i < bits.length) {
            val wordIndex = bits.substring(i, i + 11).toInt(2)
            words += BIP39_ENGLISH[wordIndex]
            i += 11
        }
        return words.joinToString(" ")
    }

    /** Validates words and the checksum, then returns the original entropy. */
    fun mnemonicToEntropy(mnemonic: String): ByteArray {
        val normalized = mnemonic.trim().replace(Regex("\\s+"), " ")
        val words = if (normalized.isEmpty()) emptyList() else normalized.split(" ")
        require(words.size % 3 == 0 && words.isNotEmpty()) { "word count must be a multiple of 3" }
        val totalBits = words.size * 11
        val checksumBits = totalBits / 33
        val entropyBits = totalBits - checksumBits

        val bits = StringBuilder(totalBits)
        for (w in words) {
            val idx = index[w] ?: throw IllegalArgumentException("unknown word: $w")
            bits.append(idx.toString(2).padStart(11, '0'))
        }

        val entropy = ByteArray(entropyBits / 8)
        for (i in entropy.indices) {
            entropy[i] = bits.substring(i * 8, i * 8 + 8).toInt(2).toByte()
        }
        val hash = Sha256.hash(entropy)
        val expected = StringBuilder()
        for (b in hash) expected.append(b.toUByte().toString(2).padStart(8, '0'))
        val actualChecksum = bits.substring(entropyBits)
        require(actualChecksum == expected.substring(0, checksumBits)) { "invalid checksum" }
        return entropy
    }

    fun isValid(mnemonic: String): Boolean = runCatching { mnemonicToEntropy(mnemonic) }.isSuccess
}
