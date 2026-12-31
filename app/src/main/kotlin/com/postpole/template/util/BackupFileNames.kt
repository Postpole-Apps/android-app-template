package com.postpole.template.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pure helpers producing the suggested file names for the backup and CSV export pickers. */
object BackupFileNames {
    private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val slugPart = Regex("[a-z0-9]+")

    fun json(appName: String, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        slug(appName) + "-backup-" + date(now, zone) + ".json"

    fun csv(appName: String, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        slug(appName) + "-items-" + date(now, zone) + ".csv"

    internal fun slug(appName: String): String =
        slugPart.findAll(appName.lowercase()).joinToString("-") { it.value }.ifEmpty { "app" }

    private fun date(now: Instant, zone: ZoneId): String = dateFormat.format(now.atZone(zone))
}
