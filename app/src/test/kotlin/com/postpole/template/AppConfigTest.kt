package com.postpole.template

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URI

/**
 * Validates the per-app values in `app_config.xml`. Placeholders (`example.com`) are fine in the
 * template, so by default only the format is checked. Run with `-PstoreReady=true` before publishing
 * to also fail on any placeholder value.
 */
class AppConfigTest {

    private val storeReady = System.getProperty("storeReady") == "true"

    private fun configValue(name: String): String {
        val file = File("src/main/res/values/app_config.xml")
        assertTrue("app_config.xml not found at ${file.absolutePath}", file.exists())
        val match = Regex("<string\\s+name=\"$name\"[^>]*>([^<]*)</string>").find(file.readText())
        assertNotNull("$name is missing from app_config.xml", match)
        return match!!.groupValues[1].trim()
    }

    @Test
    fun privacyPolicyUrlIsWellFormed() {
        val url = configValue("privacy_policy_url")
        assertTrue("privacy_policy_url is not a valid https URL with a host: '$url'", isValidHttpsUrl(url))
    }

    @Test
    fun supportEmailIsWellFormed() {
        val email = configValue("support_email")
        assertTrue("support_email is not a valid email address: '$email'", isValidEmail(email))
    }

    @Test
    fun noPlaceholdersWhenStoreReady() {
        if (!storeReady) return
        val url = configValue("privacy_policy_url")
        val email = configValue("support_email")
        val placeholders = listOfNotNull(
            "privacy_policy_url ($url)".takeIf { isPlaceholder(url) },
            "support_email ($email)".takeIf { isPlaceholder(email) },
        )
        assertTrue(
            "Store readiness: replace the placeholder value(s) in app/src/main/res/values/app_config.xml " +
                "before publishing: ${placeholders.joinToString()}",
            placeholders.isEmpty(),
        )
    }

    @Test
    fun validUrlsAreAccepted() {
        assertTrue(isValidHttpsUrl("https://postpole.app/privacy"))
        assertTrue(isValidHttpsUrl("https://example.com/privacy"))
    }

    @Test
    fun malformedUrlsAreRejected() {
        assertFalse(isValidHttpsUrl("http://"))
        assertFalse(isValidHttpsUrl("https://"))
        assertFalse(isValidHttpsUrl("http://postpole.app/privacy"))
        assertFalse(isValidHttpsUrl("postpole.app/privacy"))
        assertFalse(isValidHttpsUrl("https://not a url"))
        assertFalse(isValidHttpsUrl(""))
    }

    @Test
    fun validEmailsAreAccepted() {
        assertTrue(isValidEmail("support@postpole.app"))
        assertTrue(isValidEmail("support@example.com"))
    }

    @Test
    fun malformedEmailsAreRejected() {
        assertFalse(isValidEmail("support.postpole.app"))
        assertFalse(isValidEmail("a@b@c.com"))
        assertFalse(isValidEmail("@postpole.app"))
        assertFalse(isValidEmail("support@"))
        assertFalse(isValidEmail("sup port@postpole.app"))
        assertFalse(isValidEmail(""))
    }

    @Test
    fun placeholdersAreDetected() {
        assertTrue(isPlaceholder("https://example.com/privacy"))
        assertTrue(isPlaceholder("support@example.com"))
        assertTrue(isPlaceholder("support@mail.example.com"))
        assertFalse(isPlaceholder("https://postpole.app/privacy"))
        assertFalse(isPlaceholder("support@notexample.com"))
    }

    private fun isValidHttpsUrl(value: String): Boolean {
        if (value.any { it.isWhitespace() }) return false
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    private fun isValidEmail(value: String): Boolean {
        if (value.any { it.isWhitespace() }) return false
        if (value.count { it == '@' } != 1) return false
        val local = value.substringBefore('@')
        val domain = value.substringAfter('@')
        return local.isNotEmpty() && domain.contains('.') &&
            !domain.startsWith('.') && !domain.endsWith('.')
    }

    private fun isPlaceholder(value: String): Boolean {
        val host = if (value.contains("://")) {
            runCatching { URI(value).host }.getOrNull().orEmpty()
        } else {
            value.substringAfter('@', "")
        }
        val h = host.lowercase()
        return h == "example.com" || h.endsWith(".example.com")
    }
}
