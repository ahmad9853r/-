package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthResult
import com.example.data.local.LocalAuthStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalAuthStoreTest {

    @Test
    fun firstRunLockAndVerify_enforcesSaltedHashValidationAndCooldown() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalAuthStore(context)
        store.resetCredentials()

        assertFalse(store.hasCredentials())

        val shortPass = store.verifyCredentials("trader", "123", nowMs = 1_000L)
        assertTrue(shortPass is AuthResult.Error)
        assertFalse(store.hasCredentials())

        val created = store.verifyCredentials("trader", "Secure@2026", rememberSession = true, nowMs = 2_000L)
        assertTrue(created is AuthResult.Success)
        assertEquals("trader", (created as AuthResult.Success).username)
        assertTrue(store.hasCredentials())
        assertTrue(store.isSessionActive())
        assertEquals("trader", store.getStoredUsername())

        store.clearSession()
        assertFalse(store.isSessionActive())

        val overwrite = store.setInitialCredentials("other", "Other@2026")
        assertTrue(overwrite is AuthResult.Error)

        val loginOk = store.verifyCredentials("trader", "Secure@2026", rememberSession = true, nowMs = 3_000L)
        assertTrue(loginOk is AuthResult.Success)
        assertTrue(store.isSessionActive())

        repeat(4) { i ->
            val fail = store.verifyCredentials("trader", "WrongPass", nowMs = 10_000L + i)
            assertTrue(fail is AuthResult.Error)
            assertEquals(0L, (fail as AuthResult.Error).lockoutRemainingSec)
        }
        val fifthFail = store.verifyCredentials("trader", "WrongPass", nowMs = 10_010L)
        assertTrue(fifthFail is AuthResult.Error)
        assertTrue((fifthFail as AuthResult.Error).lockoutRemainingSec > 0L)

        val blocked = store.verifyCredentials("trader", "Secure@2026", nowMs = 15_000L)
        assertTrue(blocked is AuthResult.Error)
        assertTrue((blocked as AuthResult.Error).lockoutRemainingSec > 0L)

        val unlocked = store.verifyCredentials("trader", "Secure@2026", nowMs = 50_000L)
        assertTrue(unlocked is AuthResult.Success)
    }

    @Test
    fun normalizationAndReset_handleMixedCaseUsernamePersianDigitsAndStaleLockout() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalAuthStore(context)
        store.resetCredentials()

        val created = store.verifyCredentials("  Trader\u200E ", "Secure@2026", rememberSession = true, nowMs = 1_000L)
        assertTrue(created is AuthResult.Success)
        assertEquals("trader", (created as AuthResult.Success).username)

        // Mixed-case username + Persian digits in password + bidi mark
        val loginNormalized = store.verifyCredentials("TRADER", "Secure@۲۰۲۶\u200F", rememberSession = true, nowMs = 2_000L)
        assertTrue(loginNormalized is AuthResult.Success)
        assertEquals("trader", (loginNormalized as AuthResult.Success).username)

        // Wrong password still fails and locks after 5 attempts
        repeat(5) { i ->
            store.verifyCredentials("trader", "WrongPass", nowMs = 5_000L + i)
        }
        assertTrue(store.getLockoutRemainingSec(nowMs = 6_000L) > 0L)

        // Reset clears credentials and cooldown completely
        store.resetCredentials()
        assertFalse(store.hasCredentials())
        assertFalse(store.isSessionActive())
        assertEquals(0L, store.getLockoutRemainingSec(nowMs = 6_000L))

        val freshSetup = store.verifyCredentials("newuser", "Fresh@۱۲۳", rememberSession = true, nowMs = 7_000L)
        assertTrue(freshSetup is AuthResult.Success)
        assertEquals("newuser", (freshSetup as AuthResult.Success).username)
    }
}
