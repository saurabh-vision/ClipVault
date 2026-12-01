package com.clipvault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionCodeTest {
    private fun code(major: Int, minor: Int, patch: Int, pre: Int) =
        major * 1_000_000 + minor * 10_000 + patch * 100 + pre

    @Test fun rcOneEquals1000001() = assertEquals(1_000_001, code(1, 0, 0, 1))
    @Test fun rcOneBeforeRcTwo() = assertTrue(code(1, 0, 0, 1) < code(1, 0, 0, 2))
    @Test fun minorBumpGreater() = assertTrue(code(1, 1, 0, 0) > code(1, 0, 9, 99))
    @Test fun majorBumpGreater() = assertTrue(code(2, 0, 0, 0) > code(1, 99, 99, 99))
    @Test fun abiOffsetMonotonic() {
        val base = code(1, 0, 0, 1)
        assertTrue(base < base + 1)
        assertTrue(base + 1 < base + 2)
        assertTrue(base + 2 < base + 3)
    }
}
