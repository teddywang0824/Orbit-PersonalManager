package com.orbit.personalmanager

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeadlineTest {
    private val today = LocalDate.parse("2026-12-16")

    @Test
    fun labelSaysHowFarAwayWithoutCallingItOverdue() {
        assertEquals("期限 12/20 · 還有 4 天", Deadline.label(LocalDate.parse("2026-12-20"), today))
        assertEquals("期限 12/16 · 就是今天", Deadline.label(today, today))
        assertEquals("期限 12/1 · 已過期限", Deadline.label(LocalDate.parse("2026-12-01"), today))
        assertEquals("期限 2027/1/5 · 還有 20 天", Deadline.label(LocalDate.parse("2027-01-05"), today))
    }

    @Test
    fun leadAndParsing() {
        assertEquals("期限當天", Deadline.lead(0))
        assertEquals("期限前 7 天", Deadline.lead(7))
        assertEquals(LocalDate.parse("2026-12-20"), Deadline.parse("2026-12-20"))
        assertNull(Deadline.parse(null))
        assertNull(Deadline.parse("12/20"))
    }
}
