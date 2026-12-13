package com.azan.app.calculation

import com.azan.app.model.DailyPrayerSchedule
import com.azan.app.model.PrayerName
import com.azan.app.model.PrayerScheduleItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Computes daily Islamic prayer times using the ISNA (Islamic Society of North America)
 * astronomical standard: Fajr 15.0 deg, Isha 15.0 deg, Standard/Shafi Asr (shadow factor 1.0).
 */
object IsnaPrayerCalculator {

    private const val FAJR_ANGLE = 15.0
    private const val ISHA_ANGLE = 15.0
    private const val SUNSET_ANGLE = 0.833
    private const val ASR_SHADOW_FACTOR = 1.0

    fun calculateForDate(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        zoneId: ZoneId
    ): DailyPrayerSchedule {
        val jd = julianDay(date.year, date.monthValue, date.dayOfMonth) - longitude / 360.0
        val timezoneHours = zoneId.rules.getOffset(
            date.atStartOfDay(zoneId).toInstant()
        ).totalSeconds / 3600.0

        val (declination, eqt) = solarPosition(jd + 0.5)
        val solarNoon = 12.0 + timezoneHours - longitude / 15.0 - eqt

        val fajrHour = solarNoon - hourAngle(FAJR_ANGLE, latitude, declination)
        val dhuhrHour = solarNoon + 1.0 / 60.0
        val asrHour = solarNoon + asrHourAngle(ASR_SHADOW_FACTOR, latitude, declination)
        val maghribHour = solarNoon + hourAngle(SUNSET_ANGLE, latitude, declination)
        val ishaHour = solarNoon + hourAngle(ISHA_ANGLE, latitude, declination)

        val dayStartMillis = date.atStartOfDay(zoneId).toInstant().toEpochMilli()

        val items = listOf(
            PrayerScheduleItem(PrayerName.FAJR, hoursToEpochMillis(dayStartMillis, fajrHour)),
            PrayerScheduleItem(PrayerName.DHUHR, hoursToEpochMillis(dayStartMillis, dhuhrHour)),
            PrayerScheduleItem(PrayerName.ASR, hoursToEpochMillis(dayStartMillis, asrHour)),
            PrayerScheduleItem(PrayerName.MAGHRIB, hoursToEpochMillis(dayStartMillis, maghribHour)),
            PrayerScheduleItem(PrayerName.ISHA, hoursToEpochMillis(dayStartMillis, ishaHour))
        )
        return DailyPrayerSchedule(date = date, prayers = items)
    }

    fun findNextPrayer(
        nowMillis: Long,
        latitude: Double,
        longitude: Double,
        zoneId: ZoneId
    ): PrayerScheduleItem {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val todaySchedule = calculateForDate(today, latitude, longitude, zoneId)
        todaySchedule.prayers.firstOrNull { it.epochMillis > nowMillis }?.let { return it }

        val tomorrowSchedule = calculateForDate(today.plusDays(1), latitude, longitude, zoneId)
        return tomorrowSchedule.prayers.first()
    }

    private fun hoursToEpochMillis(dayStartMillis: Long, fractionalHours: Double): Long {
        val minutes = (fractionalHours * 60.0).roundToLong()
        return dayStartMillis + minutes * 60_000L
    }

    private fun julianDay(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2.0 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private data class SolarPosition(val declinationDeg: Double, val equationOfTimeHours: Double)

    private fun solarPosition(jd: Double): SolarPosition {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2.0 * g))
        val e = 23.439 - 0.00000036 * d

        val ra = radToDeg(atan2(cosDeg(e) * sinDeg(l), cosDeg(l))) / 15.0
        val eqt = q / 15.0 - fixHour(ra)
        val decl = radToDeg(asin(sinDeg(e) * sinDeg(l)))
        return SolarPosition(declinationDeg = decl, equationOfTimeHours = eqt)
    }

    private fun hourAngle(angleDeg: Double, latitudeDeg: Double, declinationDeg: Double): Double {
        val numerator = -sinDeg(angleDeg) - sinDeg(latitudeDeg) * sinDeg(declinationDeg)
        val denominator = cosDeg(latitudeDeg) * cosDeg(declinationDeg)
        if (denominator == 0.0) return 0.0
        val cosVal = (numerator / denominator).coerceIn(-1.0, 1.0)
        return radToDeg(acos(cosVal)) / 15.0
    }

    private fun asrHourAngle(factor: Double, latitudeDeg: Double, declinationDeg: Double): Double {
        val angleRad = atan(1.0 / (factor + tan(degToRad(kotlin.math.abs(latitudeDeg - declinationDeg)))))
        val numerator = sin(angleRad) - sinDeg(latitudeDeg) * sinDeg(declinationDeg)
        val denominator = cosDeg(latitudeDeg) * cosDeg(declinationDeg)
        if (denominator == 0.0) return 0.0
        val cosVal = (numerator / denominator).coerceIn(-1.0, 1.0)
        return radToDeg(acos(cosVal)) / 15.0
    }

    private fun degToRad(deg: Double): Double = deg * PI / 180.0
    private fun radToDeg(rad: Double): Double = rad * 180.0 / PI
    private fun sinDeg(deg: Double): Double = sin(degToRad(deg))
    private fun cosDeg(deg: Double): Double = cos(degToRad(deg))

    private fun fixAngle(angle: Double): Double {
        val mod = angle % 360.0
        return if (mod < 0.0) mod + 360.0 else mod
    }

    private fun fixHour(hour: Double): Double {
        val mod = hour % 24.0
        return if (mod < 0.0) mod + 24.0 else mod
    }
}
