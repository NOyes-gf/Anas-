package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nearchat_prefs")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class PhotoQuality(val label: String, val maxDimension: Int, val jpegQuality: Int) {
    FAST("Fast (720p)", 960, 72),
    BALANCED("Balanced (1080p)", 1440, 84),
    ORIGINAL("Original", 0, 95)
}

data class UserProfilePreferences(
    val displayName: String,
    val aboutStatus: String,
    val avatarColorIndex: Int,
    val autoAcceptIncoming: Boolean,
    val photoQuality: PhotoQuality,
    val themeMode: ThemeMode,
    val wallpaperPatternEnabled: Boolean
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val ABOUT_STATUS = stringPreferencesKey("about_status")
        val AVATAR_COLOR_INDEX = intPreferencesKey("avatar_color_index")
        val AUTO_ACCEPT = booleanPreferencesKey("auto_accept_incoming")
        val PHOTO_QUALITY = stringPreferencesKey("photo_quality")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WALLPAPER_PATTERN = booleanPreferencesKey("wallpaper_pattern")
    }

    private val defaultDeviceName: String =
        Build.MODEL?.takeIf { it.isNotBlank() } ?: "NearChat User"

    val preferencesFlow: Flow<UserProfilePreferences> = context.dataStore.data.map { prefs ->
        UserProfilePreferences(
            displayName = prefs[Keys.DISPLAY_NAME] ?: defaultDeviceName,
            aboutStatus = prefs[Keys.ABOUT_STATUS] ?: "Hey there! I am using NearChat Bluetooth.",
            avatarColorIndex = prefs[Keys.AVATAR_COLOR_INDEX] ?: 0,
            autoAcceptIncoming = prefs[Keys.AUTO_ACCEPT] ?: true,
            photoQuality = runCatching {
                PhotoQuality.valueOf(prefs[Keys.PHOTO_QUALITY] ?: PhotoQuality.BALANCED.name)
            }.getOrDefault(PhotoQuality.BALANCED),
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            wallpaperPatternEnabled = prefs[Keys.WALLPAPER_PATTERN] ?: true
        )
    }

    suspend fun updateDisplayName(name: String) {
        context.dataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().ifBlank { defaultDeviceName } }
    }

    suspend fun updateAboutStatus(status: String) {
        context.dataStore.edit { it[Keys.ABOUT_STATUS] = status.trim() }
    }

    suspend fun updateAvatarColorIndex(index: Int) {
        context.dataStore.edit { it[Keys.AVATAR_COLOR_INDEX] = index }
    }

    suspend fun updateAutoAcceptIncoming(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ACCEPT] = enabled }
    }

    suspend fun updatePhotoQuality(quality: PhotoQuality) {
        context.dataStore.edit { it[Keys.PHOTO_QUALITY] = quality.name }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateWallpaperPatternEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WALLPAPER_PATTERN] = enabled }
    }
}
