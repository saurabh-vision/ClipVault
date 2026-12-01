package com.clipvault.app.data.local

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingPreferencesTest {

    @Test
    fun defaultState_hasSafeDefaults() {
        val state = OnboardingState()
        assertFalse(state.completed)
        assertEquals(OnboardingState.DEFAULT_ONBOARDING_VERSION, state.version)
        assertEquals(1, OnboardingPreferences.CURRENT_ONBOARDING_VERSION)
    }

    @Test
    fun fakeOnboardingPreferences_roundTrip() {
        runTest {
        val preferences = FakeOnboardingPreferences()

        preferences.onboardingStateFlow.test {
            val initial = awaitItem()
            assertFalse(initial.completed)
            assertEquals(1, initial.version)

            preferences.setOnboardingCompleted(true)
            val updatedCompleted = awaitItem()
            assertTrue(updatedCompleted.completed)

            preferences.setOnboardingVersion(2)
            val updatedVersion = awaitItem()
            assertEquals(2, updatedVersion.version)

            preferences.setOnboardingCompleted(false)
            val resetCompleted = awaitItem()
            assertFalse(resetCompleted.completed)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}

