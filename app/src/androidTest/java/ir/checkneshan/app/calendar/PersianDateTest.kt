package ir.checkneshan.app.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PersianDateTest {
    @Test
    fun nowruzAndLeapEsfandRoundTrip() {
        assertDate(LocalDate.of(2024, 3, 20), PersianDate(1403, 1, 1))
        assertDate(LocalDate.of(2025, 3, 20), PersianDate(1403, 12, 30))
        assertDate(LocalDate.of(2025, 3, 21), PersianDate(1404, 1, 1))
        assertDate(LocalDate.of(2026, 11, 29), PersianDate(1405, 9, 8))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDateOutsideMonth() {
        PersianDate(1404, 12, 30).toLocalDate()
    }

    private fun assertDate(local: LocalDate, persian: PersianDate) {
        assertEquals(persian, PersianDate.from(local))
        assertEquals(local, persian.toLocalDate())
    }
}
