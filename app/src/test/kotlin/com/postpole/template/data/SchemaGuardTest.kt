package com.postpole.template.data

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fails early when the schema version is bumped without its exported JSON or a Migration. */
class SchemaGuardTest {
    private val schemaDir = File("schemas/" + AppDatabase::class.java.name)

    @Test
    fun currentVersion_hasExportedSchema() {
        val json = File(schemaDir, "${AppDatabase.VERSION}.json")
        assertTrue(
            "AppDatabase.VERSION is ${AppDatabase.VERSION} but ${json.path} is missing. " +
                "Build the app and commit the exported schema JSON.",
            json.isFile,
        )
    }

    @Test
    fun everyVersionAboveOne_hasMigrationFromPreviousVersion() {
        for (v in 2..AppDatabase.VERSION) {
            assertTrue(
                "AppDatabase is at version ${AppDatabase.VERSION} but has no Migration(${v - 1}, $v) in " +
                    "AppDatabase.MIGRATIONS. Add one; never use fallbackToDestructiveMigration.",
                AppDatabase.MIGRATIONS.any { it.startVersion == v - 1 && it.endVersion == v },
            )
        }
    }
}
