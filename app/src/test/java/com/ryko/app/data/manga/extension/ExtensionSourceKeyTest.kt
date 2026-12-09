package com.ryko.app.data.manga.extension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtensionSourceKeyTest {
    @Test
    fun parsesPackageAndPositiveNumericSourceId() {
        assertEquals(
            ExtensionSourceKey("org.example.reader", 42L),
            ExtensionSourceKey.parse("org.example.reader:42")
        )
    }

    @Test
    fun rejectsMalformedOrNonPositiveIdentifiers() {
        listOf(
            "",
            "org.example.reader",
            ":42",
            "org.example.reader:",
            "org.example.reader:0",
            "org.example.reader:-1",
            "org.example.reader:not-a-number",
            "org..reader:42",
            "org.example.reader:42:extra"
        ).forEach { value ->
            assertNull("Expected invalid source key: $value", ExtensionSourceKey.parse(value))
        }
    }
}
