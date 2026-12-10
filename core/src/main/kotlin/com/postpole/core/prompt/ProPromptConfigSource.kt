package com.postpole.core.prompt

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig

const val RC_AUTO_PROMPT_ENABLED = "pro_auto_prompt_enabled"
const val RC_AUTO_PROMPT_MIN_SESSION = "pro_auto_prompt_min_session"
const val DEFAULT_MIN_SESSION = 3

/** Supplies the clamped runtime config for one evaluation. */
fun interface ProPromptConfigSource {
    fun read(app: ProPromptAppConfig): ProPromptRuntimeConfig
}

/** Defaults only. Used when Firebase isn't configured, and in tests. */
object StaticProPromptConfig : ProPromptConfigSource {
    override fun read(app: ProPromptAppConfig) =
        ProPromptRuntimeConfig(enabled = true, minSession = DEFAULT_MIN_SESSION).coerced(app.thresholds)
}

/** Reads values from Remote Config. Abstracted so tests need no Firebase. */
interface RemoteValueReader {
    /** True only when the value was fetched from the server (not a default or a static value). */
    fun isRemote(key: String): Boolean
    fun boolean(key: String): Boolean
    fun long(key: String): Long
}

/**
 * Uses only `VALUE_SOURCE_REMOTE` values and falls back to the in-code default otherwise. It never
 * calls `setDefaultsAsync`, so it can't wipe another component's Remote Config defaults (e.g. ads).
 */
class RemoteProPromptConfig(private val reader: RemoteValueReader) : ProPromptConfigSource {
    override fun read(app: ProPromptAppConfig): ProPromptRuntimeConfig {
        val enabled = if (reader.isRemote(RC_AUTO_PROMPT_ENABLED)) {
            runCatching { reader.boolean(RC_AUTO_PROMPT_ENABLED) }.getOrDefault(true)
        } else {
            true
        }
        val minSession = remoteInt(RC_AUTO_PROMPT_MIN_SESSION) ?: DEFAULT_MIN_SESSION
        val thresholds = app.thresholds.associate { it.rcKey to (remoteInt(it.rcKey) ?: it.default) }
        return ProPromptRuntimeConfig(enabled, minSession, thresholds).coerced(app.thresholds)
    }

    private fun remoteInt(key: String): Int? {
        if (!reader.isRemote(key)) return null
        return runCatching { reader.long(key).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt() }.getOrNull()
    }
}

private class FirebaseValueReader(private val rc: FirebaseRemoteConfig) : RemoteValueReader {
    override fun isRemote(key: String) = rc.getValue(key).source == FirebaseRemoteConfig.VALUE_SOURCE_REMOTE
    override fun boolean(key: String) = rc.getBoolean(key)
    override fun long(key: String) = rc.getLong(key)
}

/** Remote Config when this app has Firebase configured, otherwise [StaticProPromptConfig]. */
fun createProPromptConfig(context: Context): ProPromptConfigSource {
    val configured = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    if (!configured) return StaticProPromptConfig
    return runCatching {
        val rc = FirebaseRemoteConfig.getInstance()
        // Refresh in the background; values apply from the next read. Failures keep the in-code defaults.
        rc.fetchAndActivate()
        RemoteProPromptConfig(FirebaseValueReader(rc))
    }.getOrDefault(StaticProPromptConfig)
}
