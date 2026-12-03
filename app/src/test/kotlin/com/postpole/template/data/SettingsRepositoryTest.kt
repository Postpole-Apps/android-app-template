package com.postpole.template.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repo: SettingsRepository
    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        repo = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
        scope.cancel()
    }

    @Test
    fun lowercaseAndPaddedCodesAreNormalisedAndStored() = runTest {
        assertTrue(repo.setDefaultCurrency("inr"))
        assertEquals("INR", repo.defaultCurrency.first())
        assertTrue(repo.setDefaultCurrency("EUR"))
        assertTrue(repo.setDefaultCurrency(" INR "))
        assertEquals("INR", repo.defaultCurrency.first())
    }

    @Test
    fun invalidCodesAreRejectedAndPreviousValueKept() = runTest {
        assertTrue(repo.setDefaultCurrency("EUR"))
        for (bad in listOf("XXXX", "", "12", "US", "   ")) {
            assertFalse("'$bad' should be rejected", repo.setDefaultCurrency(bad))
            assertEquals("EUR", repo.defaultCurrency.first())
        }
    }

    @Test
    fun corruptedStoredValueFallsBackToLocaleDefault() = runTest {
        dataStore.edit { it[stringPreferencesKey("default_currency")] = "???" }
        assertEquals("USD", repo.defaultCurrency.first())
        Locale.setDefault(Locale("en", "IN"))
        assertEquals("INR", repo.defaultCurrency.first())
    }

    @Test
    fun blankStoredValueFallsBackToLocaleDefault() = runTest {
        dataStore.edit { it[stringPreferencesKey("default_currency")] = "" }
        assertEquals("USD", repo.defaultCurrency.first())
    }

    @Test
    fun missingValueUsesLocaleDefault() = runTest {
        assertEquals("USD", repo.defaultCurrency.first())
    }

    @Test
    fun defaultCurrencyForLocales() {
        assertEquals("INR", defaultCurrencyFor(Locale("en", "IN")))
        assertEquals("USD", defaultCurrencyFor(Locale("en")))
        assertEquals("USD", defaultCurrencyFor(Locale.ROOT))
        assertEquals("USD", defaultCurrencyFor(Locale.US))
        assertEquals("JPY", defaultCurrencyFor(Locale.JAPAN))
        // Antarctica has no currency.
        assertEquals("USD", defaultCurrencyFor(Locale("en", "AQ")))
    }
}
