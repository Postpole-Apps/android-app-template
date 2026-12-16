package com.postpole.template.analytics

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Validation rules for GA4 event and parameter names. Pure functions, no Firebase. */
object AnalyticsNameRules {
    const val MAX_LENGTH = 40
    private val VALID = Regex("^[A-Za-z][A-Za-z0-9_]*$")
    private val RESERVED_PREFIXES = listOf("firebase_", "google_", "ga_")

    /** Names the template uses on purpose as GA4 standard events. */
    val ALLOWED_STANDARD_EVENTS = setOf("app_open", "first_open", "screen_view", "purchase")

    /** GA4 reserved (automatically collected) event names. */
    val RESERVED_EVENTS = setOf(
        "ad_activeview", "ad_click", "ad_exposure", "ad_query", "ad_reward", "adunit_exposure",
        "app_background", "app_clear_data", "app_exception", "app_remove", "app_store_refund",
        "app_store_subscription_cancel", "app_store_subscription_convert",
        "app_store_subscription_renew", "app_update", "app_upgrade", "dynamic_link_app_open",
        "dynamic_link_app_update", "dynamic_link_first_open", "error", "first_open", "first_visit",
        "in_app_purchase", "notification_dismiss", "notification_foreground", "notification_open",
        "notification_receive", "os_update", "screen_view", "session_start", "user_engagement",
    )

    /** Returns a list of problems for [names] (constant name to value); empty when all are valid. */
    fun validate(names: Map<String, String>, isEvent: Boolean): List<String> {
        val problems = mutableListOf<String>()
        val seen = mutableMapOf<String, String>()
        for ((constant, value) in names) {
            if (value.length > MAX_LENGTH) problems += "$constant: \"$value\" is longer than $MAX_LENGTH characters"
            if (!VALID.matches(value)) problems += "$constant: \"$value\" must match ^[A-Za-z][A-Za-z0-9_]*$"
            if (RESERVED_PREFIXES.any { value.startsWith(it) }) {
                problems += "$constant: \"$value\" uses a reserved prefix (firebase_, google_, ga_)"
            }
            if (isEvent && value in RESERVED_EVENTS && value !in ALLOWED_STANDARD_EVENTS) {
                problems += "$constant: \"$value\" is a GA4 reserved event name"
            }
            val first = seen.put(value, constant)
            if (first != null) problems += "$constant: \"$value\" duplicates $first"
        }
        return problems
    }
}

class AnalyticsNamesTest {
    private fun constants(type: Class<*>): Map<String, String> =
        type.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .onEach { it.isAccessible = true }
            .associate { it.name to it.get(null) as String }

    @Test
    fun analyticsEvents_followGa4Rules() {
        val names = constants(AnalyticsEvents::class.java)
        assertTrue("No constants found by reflection", names.isNotEmpty())
        val problems = AnalyticsNameRules.validate(names, isEvent = true)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun analyticsParams_followGa4Rules() {
        val names = constants(AnalyticsParams::class.java)
        assertTrue("No constants found by reflection", names.isNotEmpty())
        val problems = AnalyticsNameRules.validate(names, isEvent = false)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun validate_acceptsValidNames() {
        val names = mapOf("A" to "level_up", "B" to "x".repeat(40), "C" to "purchase", "D" to "app_open")
        assertEquals(emptyList<String>(), AnalyticsNameRules.validate(names, isEvent = true))
    }

    @Test
    fun validate_rejectsTooLong() {
        val problems = AnalyticsNameRules.validate(mapOf("LONG" to "x".repeat(41)), isEvent = true)
        assertEquals(1, problems.size)
        assertTrue(problems[0].startsWith("LONG:"))
    }

    @Test
    fun validate_rejectsBadCharacters() {
        for (bad in listOf("1start", "has-dash", "has space", "", "_lead", "café")) {
            val problems = AnalyticsNameRules.validate(mapOf("BAD" to bad), isEvent = false)
            assertTrue("\"$bad\" should fail", problems.any { it.startsWith("BAD:") })
        }
    }

    @Test
    fun validate_rejectsReservedPrefixes() {
        for (bad in listOf("firebase_x", "google_x", "ga_x")) {
            val problems = AnalyticsNameRules.validate(mapOf("PFX" to bad), isEvent = true)
            assertTrue("\"$bad\" should fail", problems.any { it.contains("reserved prefix") })
        }
    }

    @Test
    fun validate_rejectsReservedEventsExceptAllowList() {
        for (bad in listOf("app_remove", "session_start", "user_engagement")) {
            val problems = AnalyticsNameRules.validate(mapOf("R" to bad), isEvent = true)
            assertTrue("\"$bad\" should fail", problems.any { it.contains("reserved event") })
        }
        for (ok in AnalyticsNameRules.ALLOWED_STANDARD_EVENTS) {
            assertEquals(emptyList<String>(), AnalyticsNameRules.validate(mapOf("OK" to ok), isEvent = true))
        }
    }

    @Test
    fun validate_rejectsDuplicates() {
        // A Map cannot hold duplicate keys, but two constants can share a value.
        val problems = AnalyticsNameRules.validate(linkedMapOf("ONE" to "same", "TWO" to "same"), isEvent = true)
        assertEquals(1, problems.size)
        assertTrue(problems[0].contains("duplicates ONE"))
    }
}
