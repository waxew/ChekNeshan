package ir.checkneshan.app.calendar

import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.LocalDate

data class PersianDate(val year: Int, val month: Int, val day: Int) {
    fun toLocalDate(): LocalDate {
        require(year in 1..9999 && month in 1..12 && day in 1..31)
        val calendar = persianCalendar().apply {
            isLenient = false
            clear()
            set(year, month - 1, day)
        }
        return LocalDate.ofEpochDay(Math.floorDiv(calendar.timeInMillis, MILLIS_PER_DAY))
    }

    fun display(): String = listOf(year.toString(), month.toString().padStart(2, '0'), day.toString().padStart(2, '0'))
        .joinToString("/")
        .map { if (it in '0'..'9') '۰' + (it - '0') else it }
        .joinToString("")

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L

        fun from(date: LocalDate): PersianDate {
            val calendar = persianCalendar().apply {
                timeInMillis = Math.multiplyExact(date.toEpochDay(), MILLIS_PER_DAY)
            }
            return PersianDate(calendar[Calendar.YEAR], calendar[Calendar.MONTH] + 1, calendar[Calendar.DATE])
        }

        private fun persianCalendar(): Calendar =
            Calendar.getInstance(TimeZone.getTimeZone("UTC"), ULocale("fa_IR@calendar=persian"))
    }
}
