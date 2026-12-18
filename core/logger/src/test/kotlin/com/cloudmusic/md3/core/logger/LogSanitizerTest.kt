package com.cloudmusic.md3.core.logger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSanitizerTest {

    @Test
    fun redactsCookiesAndPhoneNumbers() {
        val raw = """Cookie: MUSIC_U=abcdef123456; __csrf=xyz987; {"phone":"13812345678","captcha":"654321"}"""
        val sanitized = LogSanitizer.sanitize(raw)
        assertFalse(sanitized.contains("abcdef123456"))
        assertFalse(sanitized.contains("xyz987"))
        assertFalse(sanitized.contains("12345678"))
        assertFalse(sanitized.contains("654321"))
        assertTrue(sanitized.contains("MUSIC_U=***REDACTED***"))
        assertTrue(sanitized.contains("138****5678"))
    }
}
