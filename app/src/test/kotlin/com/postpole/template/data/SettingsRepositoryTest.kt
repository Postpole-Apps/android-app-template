package com.postpole.template.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var originalLocale: Locale
    private lateinit var file: File

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        file = File(tmp.newFolder(), "settings.preferences_pb")
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    private fun TestScope.newStore() = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
    ) { file }

    @Test
    fun lowercaseAndPaddedCodesAreNormalised() = runTest {
        val repo = SettingsRepository(newStore())
        assertTrue(repo.setDefaultCurrency("eur"))
        assertEquals("EUR", repo.defaultCurrency.first())
        assertTrue(repo.setDefaultCurrency(" INR "))
        assertEquals("INR", repo.defaultCurrency.first())
        assertTrue(repo.setDefaultCurrency("inr"))
        assertEquals("INR", repo.defaultCurrency.first())
    }

    @Test
    fun invalidCodesAreRejectedAndPreviousValueKept() = runTest {
        val repo = SettingsRepository(newStore())
        assertTrue(repo.setDefaultCurrency("GBP"))
        for (bad in listOf("XXXX", "", "12", "US")) {
            assertFalse("rejected: $bad", repo.setDefaultCurrency(bad))
            assertEquals("GBP", repo.defaultCurrency.first())
        }
    }

    @Test
    fun corruptedStoredValueFallsBackToLocaleDefault() = runTest {
        val store = newStore()
        val key = stringPreferencesKey("default_currency")
        store.edit { it[key] = "???" }
        val repo = SettingsRepository(store)
        assertEquals("USD", repo.defaultCurrency.first())
        store.edit { it[key] = "" }
        assertEquals("USD", repo.defaultCurrency.first())
    }

    @Test
    fun unsetValueEmitsLocaleDefault() = runTest {
        Locale.setDefault(Locale.JAPAN)
        assertEquals("JPY", SettingsRepository(newStore()).defaultCurrency.first())
    }

    @Test
    fun defaultCurrencyForLocales() {
        assertEquals("INR", defaultCurrencyFor(Locale("en", "IN")))
        assertEquals("USD", defaultCurrencyFor(Locale("en")))
        assertEquals("USD", defaultCurrencyFor(Locale.ROOT))
        assertEquals("USD", defaultCurrencyFor(Locale.US))
        assertEquals("JPY", defaultCurrencyFor(Locale.JAPAN))
    }
}
