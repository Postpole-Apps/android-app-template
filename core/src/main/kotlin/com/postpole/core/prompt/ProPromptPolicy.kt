package com.postpole.core.prompt

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicReference

const val SECOND_MS = 1_000L
const val MINUTE_MS = 60 * SECOND_MS
const val HOUR_MS = 60 * MINUTE_MS
const val DAY_MS = 24 * HOUR_MS

/** A background gap of at least this long makes the next foreground a new session. */
const val SESSION_GAP_MS = 30 * MINUTE_MS

/** A prompt that qualified but could not show is dropped this long after it qualified. */
const val PENDING_EXPIRY_MS = 7 * DAY_MS

/** Nothing is shown for this long after a hard-gate paywall. */
const val HARD_GATE_QUIET_MS = 48 * HOUR_MS

const val MAX_SHEET_DISMISSALS = 3
const val MAX_CARD_DISMISSALS_PER_TRIGGER = 3
const val MIN_CARD_SESSION = 2
const val MIN_SHEET_SESSION = 3
const val MIN_MIN_SESSION = 2

/** The two prompt surfaces. [id] is the GA4 `surface` enum value. */
enum class ProPromptSurface(val id: String) { SHEET("sheet"), CARD("card") }

/** How a prompt was dismissed. [id] is the GA4 `method` enum value. A scrim tap, drag or back is [SWIPE]. */
enum class ProPromptDismissMethod(val id: String) { CLOSE("close"), NOT_NOW("not_now"), SWIPE("swipe") }

/** What the user owns. Pass `null` to the coordinator until the entitlement cache has loaded. */
enum class ProAccess { FREE, REMOVE_ADS, PRO_OWNER }

enum class RemoveAdsPolicy { CARD_ONLY, NONE }

/** The app's trigger enum implements this. */
interface ProPromptTriggerDef {
    /** GA4 `trigger` enum value, e.g. `entries_milestone`. */
    val id: String
    val defaultSurface: ProPromptSurface
}

/** The Pro-screen `trigger` value for a prompt CTA: `auto_<id>`. */
val ProPromptTriggerDef.proScreenTrigger: String get() = "auto_$id"

/** An app threshold key with a default and a min/max clamp applied in code. */
data class ProPromptThreshold(val rcKey: String, val default: Int, val min: Int, val max: Int) {
    init {
        require(min <= max) { "min must be <= max for $rcKey" }
    }

    fun clamp(value: Int?): Int = (value ?: default).coerceIn(min, max)
}

/** Hard-coded caps. Remote Config and apps may only make these stricter. */
data class ProPromptCaps(
    val minInstallAgeMs: Long = 2 * DAY_MS,
    val sheetIntervalMs: Long = 7 * DAY_MS,
    val cardIntervalMs: Long = 3 * DAY_MS,
    val cardReshowAfterDismissMs: Long = 14 * DAY_MS,
) {
    /** Raises anything below a floor to the floor. */
    fun coerced(): ProPromptCaps = ProPromptCaps(
        minInstallAgeMs = maxOf(minInstallAgeMs, FLOOR.minInstallAgeMs),
        sheetIntervalMs = maxOf(sheetIntervalMs, FLOOR.sheetIntervalMs),
        cardIntervalMs = maxOf(cardIntervalMs, FLOOR.cardIntervalMs),
        cardReshowAfterDismissMs = maxOf(cardReshowAfterDismissMs, FLOOR.cardReshowAfterDismissMs),
    )

    private companion object {
        val FLOOR = ProPromptCaps(2 * DAY_MS, 7 * DAY_MS, 3 * DAY_MS, 14 * DAY_MS)
    }
}

data class ProPromptAppConfig(
    val triggers: List<ProPromptTriggerDef>,
    val thresholds: List<ProPromptThreshold> = emptyList(),
    val removeAdsPolicy: RemoveAdsPolicy = RemoveAdsPolicy.CARD_ONLY,
    val caps: ProPromptCaps = ProPromptCaps(),
) {
    init {
        require(triggers.map { it.id }.distinct().size == triggers.size) { "Trigger ids must be unique" }
    }
}

/** App extras such as a running timer or quiet hours. A block keeps the prompt pending. */
fun interface ProPromptGuard {
    fun blocks(): Boolean
}

/**
 * Remote values for one evaluation. [coerced] clamps everything: min session floor 2 and each
 * threshold into its min/max range (a missing key takes the default).
 */
data class ProPromptRuntimeConfig(
    val enabled: Boolean = true,
    val minSession: Int = 3,
    val thresholds: Map<String, Int> = emptyMap(),
) {
    fun coerced(known: List<ProPromptThreshold> = emptyList()): ProPromptRuntimeConfig = copy(
        minSession = maxOf(minSession, MIN_MIN_SESSION),
        thresholds = known.associate { it.rcKey to it.clamp(thresholds[it.rcKey]) },
    )
}

/** Why [ProPromptPolicy.evaluate] did or did not allow a prompt. */
enum class ProPromptOutcome {
    SHOW,
    NOT_PENDING,
    EXPIRED,
    DISABLED,
    PRO_OWNER,
    REMOVE_ADS_OFF,
    FIRST_SESSION,
    MIN_SESSION,
    TOO_SOON_AFTER_INSTALL,
    SESSION_CAP,
    INTERSTITIAL_SESSION,
    QUIET_SESSION,
    HARD_GATE,
    GUARD,
    SOFT_WINDOW,
    SHEET_DISMISS_LIMIT,
    NO_CARD_SLOT,
    CARD_INTERVAL,
    CARD_COOLDOWN,
    CARD_DISMISS_LIMIT,
}

data class ProPromptDecision(val outcome: ProPromptOutcome, val surface: ProPromptSurface? = null) {
    val show: Boolean get() = outcome == ProPromptOutcome.SHOW
}

/** One entry per trigger. [asCard] is set when a sheet was earned in a quiet session. */
data class PendingProPrompt(val trigger: String, val qualifiedAt: Long, val asCard: Boolean = false)

/**
 * Everything the policy knows. The first block is persisted; the session block is in memory only
 * and starts clean with every session.
 */
data class ProPromptState(
    val sessionCount: Int = 0,
    val installedAt: Long = 0L,
    val lastSheetShownAt: Long? = null,
    val lastCardShownAt: Long? = null,
    val sheetDismissals: Int = 0,
    val cardDismissals: Map<String, Int> = emptyMap(),
    val cardLastDismissedAt: Map<String, Long> = emptyMap(),
    val lastHardGateAt: Long? = null,
    val pending: Map<String, PendingProPrompt> = emptyMap(),
    // Session scoped, never persisted.
    val sessionStartedAt: Long = 0L,
    val lastBackgroundedAt: Long? = null,
    val proPromptShownThisSession: Boolean = false,
    val interstitialShownThisSession: Boolean = false,
    val quietSession: Boolean = false,
) {
    /** A copy with every session field reset: what a store keeps. */
    fun persistedOnly() = copy(
        sessionStartedAt = 0L,
        lastBackgroundedAt = null,
        proPromptShownThisSession = false,
        interstitialShownThisSession = false,
        quietSession = false,
    )
}

interface ProPromptStateStore {
    /** Loads the persisted fields. Session fields come back at their defaults. */
    suspend fun load(): ProPromptState

    /** Persists the persisted fields of [state]. */
    suspend fun save(state: ProPromptState)
}

class InMemoryProPromptStateStore(initial: ProPromptState = ProPromptState()) : ProPromptStateStore {
    private val ref = AtomicReference(initial)
    override suspend fun load(): ProPromptState = ref.get()
    override suspend fun save(state: ProPromptState) = ref.set(state.persistedOnly())
}

/**
 * The only place that decides whether an automatic Pro prompt may show.
 *
 * Flow: [qualify] (the app's trigger condition is met, stored as pending) -> [evaluate] (at a rest
 * point) -> [onShown] / [onDismissed]. Thread safety: state is an [AtomicReference] that is read
 * lock-free via [current]; every change goes through one [Mutex] so concurrent calls from the ads
 * code, ViewModels and lifecycle callbacks never lose an update.
 */
class ProPromptPolicy(
    private val clock: () -> Long,
    private val store: ProPromptStateStore,
    val app: ProPromptAppConfig,
    private val guard: ProPromptGuard = ProPromptGuard { false },
) {
    private val state = AtomicReference(ProPromptState())
    private val mutex = Mutex()
    private val caps = app.caps.coerced()

    /** The latest state. Safe to read from any thread. */
    val current: ProPromptState get() = state.get()

    private suspend fun mutate(block: (ProPromptState) -> ProPromptState) {
        mutex.withLock {
            val next = block(state.get())
            state.set(next)
            store.save(next)
        }
    }

    /** Cold start: loads persisted state and begins a new session. */
    suspend fun startSession() {
        mutex.withLock {
            val now = clock()
            val loaded = store.load()
            val next = newSession(loaded, now).let { if (it.installedAt == 0L) it.copy(installedAt = now) else it }
            state.set(next)
            store.save(next)
        }
    }

    private fun newSession(from: ProPromptState, now: Long) = from.copy(
        sessionCount = from.sessionCount + 1,
        sessionStartedAt = now,
        lastBackgroundedAt = null,
        proPromptShownThisSession = false,
        interstitialShownThisSession = false,
        quietSession = false,
    )

    suspend fun onBackgrounded() {
        val now = clock()
        mutex.withLock { state.set(state.get().copy(lastBackgroundedAt = now)) }
    }

    /** Returns true when the return starts a new session (>= [SESSION_GAP_MS] in the background). */
    suspend fun onForegrounded(): Boolean = mutex.withLock {
        val now = clock()
        val s = state.get()
        val away = s.lastBackgroundedAt
        if (away != null && now - away >= SESSION_GAP_MS) {
            val next = newSession(s, now)
            state.set(next)
            store.save(next)
            true
        } else {
            state.set(s.copy(lastBackgroundedAt = null))
            false
        }
    }

    /**
     * A completed save. With [earnsQuietSession] (e.g. a long pump session) prompts are blocked for the
     * rest of the session, and a sheet earned in this session becomes a card next session.
     */
    suspend fun onSaved(earnsQuietSession: Boolean = false) {
        if (!earnsQuietSession) return
        mutate { s ->
            s.copy(
                quietSession = true,
                pending = s.pending.mapValues { (id, p) ->
                    val sheet = triggerFor(id)?.defaultSurface == ProPromptSurface.SHEET
                    if (sheet && p.qualifiedAt >= s.sessionStartedAt) p.copy(asCard = true) else p
                },
            )
        }
    }

    suspend fun onHardGateShown() = mutate { it.copy(lastHardGateAt = clock()) }

    /** An interstitial showed: the Pro prompt is skipped for the rest of the session. */
    suspend fun onInterstitialShown() = mutate { it.copy(interstitialShownThisSession = true) }

    /** The trigger condition is met. Keeps the original `qualifiedAt` when already pending. */
    suspend fun qualify(trigger: ProPromptTriggerDef) {
        require(triggerFor(trigger.id) != null) { "Unknown trigger ${trigger.id}" }
        mutate { s ->
            if (trigger.id in s.pending) {
                s
            } else {
                // A sheet qualified in a quiet session is a card from the start.
                val asCard = s.quietSession && trigger.defaultSurface == ProPromptSurface.SHEET
                s.copy(pending = s.pending + (trigger.id to PendingProPrompt(trigger.id, clock(), asCard)))
            }
        }
    }

    suspend fun evaluate(
        trigger: ProPromptTriggerDef,
        config: ProPromptRuntimeConfig,
        access: ProAccess,
        hasCardSlot: Boolean,
    ): ProPromptDecision = mutex.withLock {
        val now = clock()
        val s = state.get()
        val cfg = config.coerced()
        val pending = s.pending[trigger.id] ?: return@withLock ProPromptDecision(ProPromptOutcome.NOT_PENDING)

        if (now - pending.qualifiedAt > PENDING_EXPIRY_MS) {
            val next = s.copy(pending = s.pending - trigger.id)
            state.set(next)
            store.save(next)
            return@withLock ProPromptDecision(ProPromptOutcome.EXPIRED)
        }
        fun no(outcome: ProPromptOutcome) = ProPromptDecision(outcome)
        // Too soon also covers a clock that moved backwards (negative elapsed time).
        fun within(since: Long?, window: Long) = since != null && now - since < window

        if (!cfg.enabled) return@withLock no(ProPromptOutcome.DISABLED)
        if (access == ProAccess.PRO_OWNER) return@withLock no(ProPromptOutcome.PRO_OWNER)
        if (s.sessionCount < MIN_CARD_SESSION) return@withLock no(ProPromptOutcome.FIRST_SESSION)
        if (s.interstitialShownThisSession) return@withLock no(ProPromptOutcome.INTERSTITIAL_SESSION)
        if (s.quietSession) return@withLock no(ProPromptOutcome.QUIET_SESSION)
        if (s.proPromptShownThisSession) return@withLock no(ProPromptOutcome.SESSION_CAP)
        if (within(s.lastHardGateAt, HARD_GATE_QUIET_MS)) return@withLock no(ProPromptOutcome.HARD_GATE)
        if (guard.blocks()) return@withLock no(ProPromptOutcome.GUARD)

        var surface = if (pending.asCard) ProPromptSurface.CARD else trigger.defaultSurface
        if (access == ProAccess.REMOVE_ADS) {
            if (app.removeAdsPolicy == RemoveAdsPolicy.NONE) return@withLock no(ProPromptOutcome.REMOVE_ADS_OFF)
            surface = ProPromptSurface.CARD
        }

        when (surface) {
            ProPromptSurface.SHEET -> {
                if (s.sessionCount < maxOf(MIN_SHEET_SESSION, cfg.minSession)) {
                    return@withLock no(ProPromptOutcome.MIN_SESSION)
                }
                if (s.installedAt != 0L && now - s.installedAt < caps.minInstallAgeMs) {
                    return@withLock no(ProPromptOutcome.TOO_SOON_AFTER_INSTALL)
                }
                if (s.sheetDismissals >= MAX_SHEET_DISMISSALS) return@withLock no(ProPromptOutcome.SHEET_DISMISS_LIMIT)
                if (within(s.lastSheetShownAt, caps.sheetIntervalMs)) return@withLock no(ProPromptOutcome.SOFT_WINDOW)
            }
            ProPromptSurface.CARD -> {
                if (!hasCardSlot) return@withLock no(ProPromptOutcome.NO_CARD_SLOT)
                if ((s.cardDismissals[trigger.id] ?: 0) >= MAX_CARD_DISMISSALS_PER_TRIGGER) {
                    return@withLock no(ProPromptOutcome.CARD_DISMISS_LIMIT)
                }
                if (within(s.lastCardShownAt, caps.cardIntervalMs)) return@withLock no(ProPromptOutcome.CARD_INTERVAL)
                if (within(s.cardLastDismissedAt[trigger.id], caps.cardReshowAfterDismissMs)) {
                    return@withLock no(ProPromptOutcome.CARD_COOLDOWN)
                }
            }
        }
        ProPromptDecision(ProPromptOutcome.SHOW, surface)
    }

    /** Records that a prompt is on screen. Clears its pending entry and uses the session's one slot. */
    suspend fun onShown(trigger: ProPromptTriggerDef, surface: ProPromptSurface) = mutate { s ->
        val now = clock()
        s.copy(
            proPromptShownThisSession = true,
            lastSheetShownAt = if (surface == ProPromptSurface.SHEET) now else s.lastSheetShownAt,
            lastCardShownAt = if (surface == ProPromptSurface.CARD) now else s.lastCardShownAt,
            pending = s.pending - trigger.id,
        )
    }

    suspend fun onDismissed(trigger: ProPromptTriggerDef, surface: ProPromptSurface) = mutate { s ->
        when (surface) {
            ProPromptSurface.SHEET -> s.copy(sheetDismissals = s.sheetDismissals + 1)
            ProPromptSurface.CARD -> s.copy(
                cardDismissals = s.cardDismissals + (trigger.id to (s.cardDismissals[trigger.id] ?: 0) + 1),
                cardLastDismissedAt = s.cardLastDismissedAt + (trigger.id to clock()),
            )
        }
    }

    private fun triggerFor(id: String) = app.triggers.firstOrNull { it.id == id }
}
