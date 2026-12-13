package com.azan.app.model

import java.time.LocalDate

enum class PrayerName(val displayName: String) {
    FAJR("Fajr"),
    DHUHR("Dhuhr"),
    ASR("Asr"),
    MAGHRIB("Maghrib"),
    ISHA("Isha")
}

data class PrayerScheduleItem(
    val prayer: PrayerName,
    val epochMillis: Long
)

data class DailyPrayerSchedule(
    val date: LocalDate,
    val prayers: List<PrayerScheduleItem>
)
