package ch.orellbuehler.jackdaw.ui.components

import ch.orellbuehler.jackdaw.store.CramStatus
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CramCardTest {
    private val today = LocalDate.of(2027, 1, 17)

    private fun status(
        quota: Int?,
        doneToday: Int,
    ) = CramStatus(true, 240, 84, 0, 0, "2027-01-20", quota?.let { 3 }, quota, doneToday)

    @Test
    fun countsTheDaysUntilTheExam() {
        assertEquals(0, cramDaysAway("2027-01-17", today))
        assertEquals(1, cramDaysAway("2027-01-18", today))
        assertEquals(3, cramDaysAway("2027-01-20", today))
        assertEquals(-1, cramDaysAway("2027-01-16", today))
        assertNull(cramDaysAway("soon", today))
    }

    @Test
    fun whatIsLeftTodayNeverGoesBelowZero() {
        assertEquals(42, cramToGo(status(quota = 80, doneToday = 38)))
        assertEquals(0, cramToGo(status(quota = 80, doneToday = 95)))
        assertNull(cramToGo(status(quota = null, doneToday = 5)))
    }

    @Test
    fun convertsPickerMillisToAnIsoDateWithoutTimeZoneShift() {
        assertEquals("2027-01-20", cramDateToIso(1_800_403_200_000))
        assertEquals("2027-01-19", cramDateToIso(1_800_403_200_000 - 1))
    }
}
