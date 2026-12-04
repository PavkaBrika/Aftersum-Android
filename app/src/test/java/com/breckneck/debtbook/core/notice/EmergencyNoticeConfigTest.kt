package com.breckneck.debtbook.core.notice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EmergencyNoticeConfigTest {
    private val valid = """
        {
          "enabled": true,
          "id": "incident-001",
          "title": "Важное сообщение",
          "message": "Первая строка\nВторая строка",
          "minVersionCode": 50,
          "maxVersionCode": 52,
          "expiresAt": "2026-12-04T12:00:00Z"
        }
    """.trimIndent()
    private val expiry = 1_796_385_600_000L

    @Test
    fun `notice includes the boundary versions and preserves line breaks`() {
        val notice = EmergencyNoticeConfig.read(valid, 50, expiry - 1)

        assertEquals("incident-001", notice?.id)
        assertEquals("Важное сообщение", notice?.title)
        assertEquals("Первая строка\nВторая строка", notice?.message)
        assertNotNull(EmergencyNoticeConfig.read(valid, 52, expiry - 1))
        assertNull(EmergencyNoticeConfig.read(valid, 49, expiry - 1))
        assertNull(EmergencyNoticeConfig.read(valid, 53, expiry - 1))
        assertNull(EmergencyNoticeConfig.read(valid, 51, expiry))
    }

    @Test
    fun `null targeting fields leave the notice open to other versions and dates`() {
        val untargeted = valid
            .replace("50,", "null,")
            .replace("52,", "null,")
            .replace("\"2026-12-04T12:00:00Z\"", "null")

        assertNotNull(EmergencyNoticeConfig.read(untargeted, 1, expiry + 1))
    }

    @Test
    fun `disabled and invalid notices are ignored`() {
        val invalid = listOf(
            valid.replace("true", "false"),
            valid.replace("true", "\"true\""),
            valid.replace("Важное сообщение", " "),
            valid.replace("50,", "\"50\","),
            valid.replace("50,", "53,"),
            valid.replace("2026-12-04", "2026-02-30"),
            valid.replace("\"id\"", "'id'"),
            "$valid{}",
            "{",
        )

        invalid.forEach { assertNull(it, EmergencyNoticeConfig.read(it, 51, expiry - 1)) }
    }
}
