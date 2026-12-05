package com.fireiptv.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fireiptv.core.data.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** How a channel starts: as soon as possible, or after a longer buffer that rides out weak Wi-Fi. */
enum class StartMode { FAST, STABLE }

/** How old a playlist may get before the app reloads it by itself, when it opens. */
enum class RefreshInterval(val days: Int) { DAY(1), THREE_DAYS(3), WEEK(7) }

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** App settings, read once at start and kept current, so screens can use the value without waiting. */
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
    @param:ApplicationScope scope: CoroutineScope,
) {
    private val store = context.settingsStore

    // An unreadable settings file falls back to defaults instead of crashing the app.
    private val prefs = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val startMode: StateFlow<StartMode> = prefs
        .map { prefs -> prefs[START_MODE]?.let { name -> StartMode.entries.firstOrNull { it.name == name } } ?: StartMode.FAST }
        .stateIn(scope, SharingStarted.Eagerly, StartMode.FAST)

    /** Channel logos; off means the app makes no image requests at all. */
    val logosEnabled: StateFlow<Boolean> = prefs
        .map { it[LOGOS_ENABLED] ?: true }
        .stateIn(scope, SharingStarted.Eagerly, true)

    /**
     * The player asks the screen for 50 Hz on 25/50 fps channels and 60 Hz on 30/60 fps, so frames
     * aren't shown for uneven times. Off by default: the screen goes black for about a second at each change.
     */
    val matchFrameRate: StateFlow<Boolean> = prefs
        .map { it[MATCH_FRAME_RATE] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val savedRefreshInterval: Flow<RefreshInterval> = prefs.map { prefs ->
        prefs[REFRESH_INTERVAL]?.let { name -> RefreshInterval.entries.firstOrNull { it.name == name } } ?: RefreshInterval.WEEK
    }

    val refreshInterval: StateFlow<RefreshInterval> = savedRefreshInterval
        .stateIn(scope, SharingStarted.Eagerly, RefreshInterval.WEEK)

    /** [refreshInterval] as saved, waiting for the settings file when the app has just started. */
    suspend fun loadRefreshInterval(): RefreshInterval = savedRefreshInterval.first()

    /**
     * The playlist home shows, or null for the first one. A plain flow, not a state with a default,
     * so home doesn't flash the first playlist before the saved choice is read.
     */
    val activePlaylistId: Flow<Long?> = prefs.map { it[ACTIVE_PLAYLIST] }.distinctUntilChanged()

    suspend fun setActivePlaylistId(id: Long) {
        store.edit { it[ACTIVE_PLAYLIST] = id }
    }

    suspend fun setStartMode(mode: StartMode) {
        store.edit { it[START_MODE] = mode.name }
    }

    suspend fun setLogosEnabled(enabled: Boolean) {
        store.edit { it[LOGOS_ENABLED] = enabled }
    }

    suspend fun setMatchFrameRate(enabled: Boolean) {
        store.edit { it[MATCH_FRAME_RATE] = enabled }
    }

    suspend fun setRefreshInterval(interval: RefreshInterval) {
        store.edit { it[REFRESH_INTERVAL] = interval.name }
    }

    private companion object {
        val START_MODE = stringPreferencesKey("start_mode")
        val LOGOS_ENABLED = booleanPreferencesKey("logos_enabled")
        val ACTIVE_PLAYLIST = longPreferencesKey("active_playlist")
        val MATCH_FRAME_RATE = booleanPreferencesKey("match_frame_rate")
        val REFRESH_INTERVAL = stringPreferencesKey("refresh_interval")
    }
}
