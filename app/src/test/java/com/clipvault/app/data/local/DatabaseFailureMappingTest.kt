package com.clipvault.app.data.local

import com.clipvault.app.security.CryptoError
import org.junit.Assert.assertEquals
import org.junit.Test

class DatabaseFailureMappingTest {

    @Test
    fun mapsKeyInvalidated() {
        assertEquals(DatabaseFailure.KEY_INVALIDATED, CryptoError.KEY_INVALIDATED.toDatabaseFailure())
    }

    @Test
    fun mapsKeyUnavailableAndAuthRequired() {
        assertEquals(DatabaseFailure.KEY_UNAVAILABLE, CryptoError.KEY_UNAVAILABLE.toDatabaseFailure())
        assertEquals(DatabaseFailure.KEY_UNAVAILABLE, CryptoError.AUTH_REQUIRED.toDatabaseFailure())
        assertEquals(DatabaseFailure.KEY_UNAVAILABLE, CryptoError.THROTTLED.toDatabaseFailure())
    }

    @Test
    fun mapsCorruptionAndWrongKey() {
        assertEquals(DatabaseFailure.WRONG_KEY_OR_CORRUPT, CryptoError.WRONG_KEY_OR_TAMPERED.toDatabaseFailure())
        assertEquals(DatabaseFailure.WRONG_KEY_OR_CORRUPT, CryptoError.MALFORMED.toDatabaseFailure())
        assertEquals(DatabaseFailure.WRONG_KEY_OR_CORRUPT, CryptoError.UNSUPPORTED_VERSION.toDatabaseFailure())
        assertEquals(DatabaseFailure.WRONG_KEY_OR_CORRUPT, CryptoError.WEAK_PASSPHRASE.toDatabaseFailure())
    }

    @Test
    fun mapsUnknownAndUnsupportedDevice() {
        assertEquals(DatabaseFailure.UNKNOWN, CryptoError.UNKNOWN.toDatabaseFailure())
        assertEquals(DatabaseFailure.UNKNOWN, CryptoError.UNSUPPORTED_DEVICE.toDatabaseFailure())
    }
}

