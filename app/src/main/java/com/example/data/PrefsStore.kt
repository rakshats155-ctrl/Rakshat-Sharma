package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vesperDataStore: DataStore<Preferences> by preferencesDataStore(name = "vesper_prefs")

class PrefsStore(private val context: Context) {
    private val darkModeKey = booleanPreferencesKey("dark_mode_override")
    private val useSystemThemeKey = booleanPreferencesKey("use_system_theme")
    private val wallpaperKey = booleanPreferencesKey("show_chat_wallpaper")

    val useSystemTheme: Flow<Boolean> = context.vesperDataStore.data.map { prefs ->
        prefs[useSystemThemeKey] ?: true
    }

    val darkMode: Flow<Boolean> = context.vesperDataStore.data.map { prefs ->
        prefs[darkModeKey] ?: false
    }

    val showWallpaper: Flow<Boolean> = context.vesperDataStore.data.map { prefs ->
        prefs[wallpaperKey] ?: true
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.vesperDataStore.edit { prefs ->
            prefs[useSystemThemeKey] = false
            prefs[darkModeKey] = enabled
        }
    }

    suspend fun setUseSystemTheme(enabled: Boolean) {
        context.vesperDataStore.edit { prefs ->
            prefs[useSystemThemeKey] = enabled
        }
    }

    suspend fun setShowWallpaper(enabled: Boolean) {
        context.vesperDataStore.edit { prefs ->
            prefs[wallpaperKey] = enabled
        }
    }
}
