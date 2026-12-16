package com.liuguang.player.crash

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun safeModeThresholdMatchesOneTwoAndReset() {
        assertFalse(CrashGuard.shouldEnterSafeMode(0))
        assertFalse(CrashGuard.shouldEnterSafeMode(1))
        assertTrue(CrashGuard.shouldEnterSafeMode(2))
        assertTrue(CrashGuard.shouldEnterSafeMode(5))
    }

    @Test
    fun payloadContainsOnlyAllowedFieldsAndTruncatesMessageAndStack() {
        val longMessage = "E".repeat(500)
        val ex = IllegalStateException(longMessage).apply {
            stackTrace = Array(60) { i ->
                StackTraceElement("com.liuguang.player.TestClass", "fn$i", "Test.kt", i + 1)
            }
        }
        val payload = CrashGuard.buildPayload(
            throwable = ex,
            activityName = "MainActivity",
            versionCode = 19,
            versionName = "0.2.0.1",
            androidVersion = "10 (API 29)",
            deviceModel = "OnePlus ONEPLUS A6000",
        )
        assertEquals(300, payload.message.length)
        assertEquals(30, payload.stackTrace.size)
        assertEquals("java.lang.IllegalStateException", payload.exceptionClass)
        assertEquals("MainActivity", payload.activityName)

        val serialized = CrashGuard.serializePayload(payload)
        val keys = Json.parseToJsonElement(serialized).jsonObject.keys
        assertEquals(
            setOf(
                "versionCode",
                "versionName",
                "androidVersion",
                "deviceModel",
                "exceptionClass",
                "message",
                "stackTrace",
                "activityName",
            ),
            keys,
        )
    }

    @Test
    fun saveCrashFileKeepsAtMostFiveLatestFiles() {
        val dir = tempFolder.newFolder("crash")
        val payload = CrashGuard.buildPayload(
            throwable = RuntimeException("boom"),
            activityName = "MainActivity",
            versionCode = 19,
            versionName = "0.2.0.1",
            androidVersion = "10 (API 29)",
            deviceModel = "TestDevice",
        )
        for (i in 1..7) {
            CrashGuard.saveCrashFile(dir, payload, timestampMs = 1_700_000_000_000L + i)
        }
        val remaining = dir.listFiles()?.map { it.name }?.sorted().orEmpty()
        assertEquals(5, remaining.size)
        assertEquals("1700000000003.json", remaining.first())
        assertEquals("1700000000007.json", remaining.last())
    }
}
