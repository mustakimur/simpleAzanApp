package com.azan.app.calculation

import com.azan.app.model.PrayerName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class IsnaPrayerCalculatorTest {

    @Test
    fun losAngelesWinterScheduleIsChronologicalAndAccurate() {
        val zone = ZoneId.of("America/Los_Angeles")
        val date = LocalDate.of(2026, 12, 12)
        val schedule = IsnaPrayerCalculator.calculateForDate(date, 34.0522, -118.2437, zone)

        assertEquals(5, schedule.prayers.size)
        for (i in 0 until schedule.prayers.size - 1) {
            assertTrue(
                "Expected ${schedule.prayers[i].prayer} before ${schedule.prayers[i + 1].prayer}",
                schedule.prayers[i].epochMillis < schedule.prayers[i + 1].epochMillis
            )
        }

        val fajrHour = Instant.ofEpochMilli(schedule.prayers[0].epochMillis).atZone(zone).hour
        val dhuhrHour = Instant.ofEpochMilli(schedule.prayers[1].epochMillis).atZone(zone).hour
        val asrHour = Instant.ofEpochMilli(schedule.prayers[2].epochMillis).atZone(zone).hour
        val maghribHour = Instant.ofEpochMilli(schedule.prayers[3].epochMillis).atZone(zone).hour
        val ishaHour = Instant.ofEpochMilli(schedule.prayers[4].epochMillis).atZone(zone).hour

        assertTrue("Fajr hour=$fajrHour", fajrHour in 5..6)
        assertTrue("Dhuhr hour=$dhuhrHour", dhuhrHour in 11..12)
        assertTrue("Asr hour=$asrHour", asrHour in 14..15)
        assertTrue("Maghrib hour=$maghribHour", maghribHour in 16..17)
        assertTrue("Isha hour=$ishaHour", ishaHour in 17..19)
    }

    @Test
    fun losAngelesSummerScheduleIsChronologicalAndAccurate() {
        val zone = ZoneId.of("America/Los_Angeles")
        val date = LocalDate.of(2026, 6, 21)
        val schedule = IsnaPrayerCalculator.calculateForDate(date, 34.0522, -118.2437, zone)

        for (i in 0 until schedule.prayers.size - 1) {
            assertTrue(schedule.prayers[i].epochMillis < schedule.prayers[i + 1].epochMillis)
        }

        val fajrHour = Instant.ofEpochMilli(schedule.prayers[0].epochMillis).atZone(zone).hour
        val maghribHour = Instant.ofEpochMilli(schedule.prayers[3].epochMillis).atZone(zone).hour
        assertTrue("Summer Fajr hour=$fajrHour", fajrHour in 3..5)
        assertTrue("Summer Maghrib hour=$maghribHour", maghribHour in 19..20)
    }

    @Test
    fun newYorkScheduleIsChronological() {
        val zone = ZoneId.of("America/New_York")
        val date = LocalDate.of(2026, 12, 12)
        val schedule = IsnaPrayerCalculator.calculateForDate(date, 40.7128, -74.0060, zone)

        for (i in 0 until schedule.prayers.size - 1) {
            assertTrue(schedule.prayers[i].epochMillis < schedule.prayers[i + 1].epochMillis)
        }
    }

    @Test
    fun findNextPrayerRollsOverToTomorrowFajrAfterIsha() {
        val zone = ZoneId.of("America/Los_Angeles")
        val date = LocalDate.of(2026, 12, 12)
        val today = IsnaPrayerCalculator.calculateForDate(date, 34.0522, -118.2437, zone)
        val afterIshaMillis = today.prayers.last().epochMillis + 60_000L

        val next = IsnaPrayerCalculator.findNextPrayer(afterIshaMillis, 34.0522, -118.2437, zone)
        assertEquals(PrayerName.FAJR, next.prayer)
        assertTrue(next.epochMillis > afterIshaMillis)
    }
}
