package com.clipvault.app.data.local.converter

import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {

    private val converters = Converters()

    @Test
    fun clipType_roundTripValidEnums() {
        for (type in ClipType.entries) {
            val stringVal = converters.fromClipType(type)
            val parsed = converters.toClipType(stringVal)
            assertEquals(type, parsed)
        }
    }

    @Test
    fun clipType_fallbackOnCorruptedOrUnknownString() {
        assertEquals(ClipType.TEXT, converters.toClipType(null))
        assertEquals(ClipType.TEXT, converters.toClipType(""))
        assertEquals(ClipType.TEXT, converters.toClipType("NON_EXISTENT_FUTURE_TYPE"))
    }

    @Test
    fun clipSource_roundTripValidEnums() {
        for (source in ClipSource.entries) {
            val stringVal = converters.fromClipSource(source)
            val parsed = converters.toClipSource(stringVal)
            assertEquals(source, parsed)
        }
    }

    @Test
    fun clipSource_fallbackOnCorruptedOrUnknownString() {
        assertEquals(ClipSource.MANUAL, converters.toClipSource(null))
        assertEquals(ClipSource.MANUAL, converters.toClipSource(""))
        assertEquals(ClipSource.MANUAL, converters.toClipSource("UNKNOWN_DEVICE_SOURCE"))
    }
}

