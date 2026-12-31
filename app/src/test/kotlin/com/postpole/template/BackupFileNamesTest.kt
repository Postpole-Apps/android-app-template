package com.postpole.template

import com.postpole.template.util.BackupFileNames
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupFileNamesTest {
    private val noon = Instant.parse("2026-12-16T12:00:00Z")

    @Test fun jsonUsesSlugAndDate() {
        assertEquals("ghar-khata-backup-2026-12-16.json", BackupFileNames.json("Ghar Khata", noon, ZoneOffset.UTC))
    }

    @Test fun csvUsesItemsName() {
        assertEquals("ghar-khata-items-2026-12-16.csv", BackupFileNames.csv("Ghar Khata", noon, ZoneOffset.UTC))
    }

    @Test fun slugCollapsesPunctuationAndTrims() {
        assertEquals("my-app-2", BackupFileNames.slug("  My_App!! #2 "))
    }

    @Test fun punctuationOnlyFallsBackToApp() {
        assertEquals("app-backup-2026-12-16.json", BackupFileNames.json("!!! ---", noon, ZoneOffset.UTC))
        assertEquals("app", BackupFileNames.slug(""))
    }

    @Test fun dateUsesGivenZoneAroundMidnight() {
        val instant = Instant.parse("2026-12-16T20:00:00Z")
        assertEquals("a-backup-2026-12-16.json", BackupFileNames.json("A", instant, ZoneOffset.UTC))
        // 20:00Z is already 01:30 on the 17th in Asia/Kolkata (+05:30).
        assertEquals("a-backup-2026-12-17.json", BackupFileNames.json("A", instant, ZoneId.of("Asia/Kolkata")))
        // 03:00Z on the 17th is still the 16th in New York (-05:00).
        assertEquals(
            "a-items-2026-12-16.csv",
            BackupFileNames.csv("A", Instant.parse("2026-12-17T03:00:00Z"), ZoneId.of("America/New_York")),
        )
    }
}
