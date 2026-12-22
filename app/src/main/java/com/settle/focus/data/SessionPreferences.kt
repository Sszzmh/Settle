package com.settle.focus.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.settle.focus.domain.ActiveSessionSnapshot
import com.settle.focus.domain.AppColorTheme
import com.settle.focus.domain.FocusBackdrop
import com.settle.focus.domain.SessionStatus
import com.settle.focus.domain.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.YearMonth

val Context.settleDataStore: DataStore<Preferences> by preferencesDataStore(name = "settle_prefs")

class SessionPreferences(private val context: Context) {

    companion object {
        const val MAX_MONTHLY_EARLY_EXITS = 3

        private val KEY_STATUS = stringPreferencesKey("session_status")
        private val KEY_SESSION_ID = stringPreferencesKey("session_id")
        private val KEY_TOTAL_DURATION_MS = longPreferencesKey("total_duration_ms")
        private val KEY_REMAINING_AT_ANCHOR_MS = longPreferencesKey("remaining_at_anchor_ms")
        private val KEY_ANCHOR_ELAPSED_MS = longPreferencesKey("anchor_elapsed_ms")
        private val KEY_ANCHOR_WALL_MS = longPreferencesKey("anchor_wall_ms")
        private val KEY_BOOT_COUNT = intPreferencesKey("boot_count")
        private val KEY_SESSION_WHITELIST = stringSetPreferencesKey("session_whitelist")
        private val KEY_LAST_COMPLETED_DURATION_MS = longPreferencesKey("last_completed_duration_ms")
        private val KEY_LAST_COMPLETED_EARLY = booleanPreferencesKey("last_completed_early")

        private val KEY_SELECTED_DURATION_MIN = intPreferencesKey("selected_duration_min")
        private val KEY_SAVED_WHITELIST = stringSetPreferencesKey("saved_whitelist")
        private val KEY_BACKDROP = stringPreferencesKey("focus_backdrop")
        private val KEY_CUSTOM_BACKDROP_PATH = stringPreferencesKey("custom_backdrop_path")
        private val KEY_APP_COLOR_THEME = stringPreferencesKey("app_color_theme")
        private val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        private val KEY_VIBRATE_ON_COMPLETE = booleanPreferencesKey("vibrate_on_complete")

        private val KEY_EARLY_EXIT_MONTH = stringPreferencesKey("early_exit_month")
        private val KEY_EARLY_EXIT_USED = intPreferencesKey("early_exit_used")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }

    private fun currentYearMonthKey(): String = YearMonth.now().toString()

    private fun mapSnapshot(prefs: Preferences): ActiveSessionSnapshot {
        val status = prefs[KEY_STATUS]?.let {
            runCatching { SessionStatus.valueOf(it) }.getOrDefault(SessionStatus.IDLE)
        } ?: SessionStatus.IDLE
        return ActiveSessionSnapshot(
            status = status,
            sessionId = prefs[KEY_SESSION_ID] ?: "",
            totalDurationMs = prefs[KEY_TOTAL_DURATION_MS] ?: (45 * 60_000L),
            remainingAtAnchorMs = prefs[KEY_REMAINING_AT_ANCHOR_MS] ?: 0L,
            anchorElapsedMs = prefs[KEY_ANCHOR_ELAPSED_MS] ?: 0L,
            anchorWallClockMs = prefs[KEY_ANCHOR_WALL_MS] ?: 0L,
            bootCount = prefs[KEY_BOOT_COUNT] ?: 0,
            sessionWhitelist = prefs[KEY_SESSION_WHITELIST] ?: emptySet(),
            lastCompletedDurationMs = prefs[KEY_LAST_COMPLETED_DURATION_MS] ?: 0L,
            lastCompletedWasEarlyExit = prefs[KEY_LAST_COMPLETED_EARLY] ?: false
        )
    }

    val sessionSnapshotFlow: Flow<ActiveSessionSnapshot> = context.settleDataStore.data
        .map(::mapSnapshot)
        .distinctUntilChanged()

    val userSettingsFlow: Flow<UserSettings> = context.settleDataStore.data
        .map { prefs ->
            val savedMonth = prefs[KEY_EARLY_EXIT_MONTH]
            val used = if (savedMonth == currentYearMonthKey()) prefs[KEY_EARLY_EXIT_USED] ?: 0 else 0
            UserSettings(
                selectedDurationMinutes = prefs[KEY_SELECTED_DURATION_MIN] ?: 45,
                savedWhitelist = prefs[KEY_SAVED_WHITELIST] ?: emptySet(),
                backdrop = FocusBackdrop.fromKey(prefs[KEY_BACKDROP]),
                customBackdropPath = prefs[KEY_CUSTOM_BACKDROP_PATH],
                appColorTheme = AppColorTheme.fromKey(prefs[KEY_APP_COLOR_THEME]),
                keepScreenOn = prefs[KEY_KEEP_SCREEN_ON] ?: false,
                vibrateOnComplete = prefs[KEY_VIBRATE_ON_COMPLETE] ?: true,
                remainingEarlyExits = (MAX_MONTHLY_EARLY_EXITS - used).coerceAtLeast(0),
                onboardingDone = prefs[KEY_ONBOARDING_DONE] ?: false
            )
        }
        .distinctUntilChanged()

    suspend fun readSnapshotOnce(): ActiveSessionSnapshot = sessionSnapshotFlow.first()

    suspend fun isVibrateOnCompleteEnabled(): Boolean =
        context.settleDataStore.data.first()[KEY_VIBRATE_ON_COMPLETE] ?: true

    /**
     * 原子单次事务同时落盘默认时长与 RUNNING 会话快照，
     * 彻底根除双次 edit 引起的旧 IDLE 快照异步迟到覆写竞态。
     */
    suspend fun saveStartedSessionAtomically(
        durationMinutes: Int,
        snapshot: ActiveSessionSnapshot
    ) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_SELECTED_DURATION_MIN] = durationMinutes.coerceIn(1, 360)
            writeSnapshotLocked(prefs, snapshot)
        }
    }

    suspend fun saveSessionSnapshot(snapshot: ActiveSessionSnapshot) {
        context.settleDataStore.edit { prefs ->
            writeSnapshotLocked(prefs, snapshot)
        }
    }

    private fun writeSnapshotLocked(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        snapshot: ActiveSessionSnapshot
    ) {
        prefs[KEY_STATUS] = snapshot.status.name
        prefs[KEY_SESSION_ID] = snapshot.sessionId
        prefs[KEY_TOTAL_DURATION_MS] = snapshot.totalDurationMs
        prefs[KEY_REMAINING_AT_ANCHOR_MS] = snapshot.remainingAtAnchorMs
        prefs[KEY_ANCHOR_ELAPSED_MS] = snapshot.anchorElapsedMs
        prefs[KEY_ANCHOR_WALL_MS] = snapshot.anchorWallClockMs
        prefs[KEY_BOOT_COUNT] = snapshot.bootCount
        prefs[KEY_SESSION_WHITELIST] = snapshot.sessionWhitelist
        prefs[KEY_LAST_COMPLETED_DURATION_MS] = snapshot.lastCompletedDurationMs
        prefs[KEY_LAST_COMPLETED_EARLY] = snapshot.lastCompletedWasEarlyExit
    }

    suspend fun setSelectedDurationMinutes(minutes: Int) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_SELECTED_DURATION_MIN] = minutes.coerceIn(1, 360)
        }
    }

    suspend fun setSavedWhitelist(packages: Set<String>) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_SAVED_WHITELIST] = packages
        }
    }

    suspend fun setBackdrop(backdrop: FocusBackdrop) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_BACKDROP] = backdrop.key
        }
    }

    suspend fun setCustomBackdropPath(path: String?) {
        context.settleDataStore.edit { prefs ->
            if (path.isNullOrBlank()) {
                prefs.remove(KEY_CUSTOM_BACKDROP_PATH)
                if (prefs[KEY_BACKDROP] == FocusBackdrop.CUSTOM.key) {
                    prefs[KEY_BACKDROP] = FocusBackdrop.SLATE.key
                }
            } else {
                prefs[KEY_CUSTOM_BACKDROP_PATH] = path
                prefs[KEY_BACKDROP] = FocusBackdrop.CUSTOM.key
            }
        }
    }

    suspend fun setAppColorTheme(theme: AppColorTheme) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_APP_COLOR_THEME] = theme.key
        }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_KEEP_SCREEN_ON] = enabled
        }
    }

    suspend fun setVibrateOnComplete(enabled: Boolean) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_VIBRATE_ON_COMPLETE] = enabled
        }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.settleDataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_DONE] = done
        }
    }

    suspend fun tryConsumeEarlyExitQuota(): Boolean {
        val currentMonth = currentYearMonthKey()
        var consumed = false
        context.settleDataStore.edit { prefs ->
            val savedMonth = prefs[KEY_EARLY_EXIT_MONTH]
            val used = if (savedMonth == currentMonth) prefs[KEY_EARLY_EXIT_USED] ?: 0 else 0
            if (used < MAX_MONTHLY_EARLY_EXITS) {
                prefs[KEY_EARLY_EXIT_MONTH] = currentMonth
                prefs[KEY_EARLY_EXIT_USED] = used + 1
                consumed = true
            }
        }
        return consumed
    }
}
