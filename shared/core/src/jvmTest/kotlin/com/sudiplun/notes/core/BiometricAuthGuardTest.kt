package com.sudiplun.notes.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BiometricAuthGuardTest {

    @Test
    fun supportedDeviceReturnsThePromptResult() = runTest {
        val auth = FakeBiometricAuth(supported = true, result = true)
        assertTrue(BiometricAuthGuard(auth).unlock("Unlock Note Safe"))
        assertEquals(listOf("Unlock Note Safe"), auth.prompts)
    }

    @Test
    fun cancelledPromptIsAFailedUnlock() = runTest {
        val auth = FakeBiometricAuth(supported = true, result = false)
        assertFalse(BiometricAuthGuard(auth).unlock("Unlock Note Safe"))
        assertEquals(1, auth.prompts.size)
    }

    @Test
    fun unsupportedDeviceNeverPrompts() = runTest {
        val auth = FakeBiometricAuth(supported = false, result = true)
        assertFalse(BiometricAuthGuard(auth).unlock("Unlock Note Safe"))
        assertTrue(auth.prompts.isEmpty(), "Linux/unsupported devices skip the prompt")
    }

    @Test
    fun platformErrorsAreTreatedAsAFailedUnlock() = runTest {
        val auth = FakeBiometricAuth(supported = true, result = true, fail = true)
        assertFalse(BiometricAuthGuard(auth).unlock("Unlock Note Safe"))
    }

    @Test
    fun supportCheckErrorsAreTreatedAsUnsupported() = runTest {
        val auth = FakeBiometricAuth(supported = true, result = true, failSupport = true)
        assertFalse(BiometricAuthGuard(auth).isSupported())
        assertFalse(BiometricAuthGuard(auth).unlock("Unlock Note Safe"))
    }

    private class FakeBiometricAuth(
        private val supported: Boolean,
        private val result: Boolean,
        private val fail: Boolean = false,
        private val failSupport: Boolean = false,
    ) : BiometricAuth {
        val prompts = mutableListOf<String>()

        override suspend fun isDeviceSupported(): Boolean {
            if (failSupport) error("keyguard unavailable")
            return supported
        }

        override suspend fun authenticate(reason: String): Boolean {
            prompts += reason
            if (fail) error("prompt failed")
            return result
        }
    }
}
