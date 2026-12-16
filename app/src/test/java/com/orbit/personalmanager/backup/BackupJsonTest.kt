package com.orbit.personalmanager.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupJsonTest {
    @Test
    fun valuesSurviveWritingAndReading() {
        val value = linkedMapOf<String, Any?>(
            "text" to "中文 \"quote\" \\ \n\t\u0001 end",
            "whole" to Long.MAX_VALUE,
            "negative" to -42L,
            "fraction" to 1.5,
            "yes" to true,
            "nothing" to null,
            "list" to listOf(1L, "two", listOf<Any?>(), mapOf<String, Any?>()),
        )
        assertEquals(value, BackupJson.read(BackupJson.write(value)))
    }

    @Test
    fun escapesAndWhitespaceAreRead() {
        assertEquals(mapOf("a" to listOf("é/", 2L)), BackupJson.read(" { \"a\" : [ \"\\u00e9\\/\" , 2 ] } "))
        assertEquals(-1.25e3, BackupJson.read("-1.25e3"))
    }

    @Test
    fun malformedJsonIsRefused() {
        listOf("{", "[1,]", "{\"a\":1,}", "{\"a\":1,\"a\":2}", "01x", "\"open", "tru", "1 2", "{a:1}", "\"\\x\"", "99999999999999999999")
            .forEach { text -> assertThrows(text, BackupFormatException::class.java) { BackupJson.read(text) } }
    }

    @Test
    fun deepNestingIsRefused() {
        assertThrows(BackupFormatException::class.java) { BackupJson.read("[".repeat(100) + "]".repeat(100)) }
    }
}
