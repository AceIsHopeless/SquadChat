package com.squadchat.app.data

import android.content.Context
import android.content.SharedPreferences
import com.squadchat.app.core.model.AppSettings
import com.squadchat.app.core.model.OverlayAnchor
import com.squadchat.app.core.model.OverlayMode
import com.squadchat.app.core.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings kept in SharedPreferences, exposed as a StateFlow. */
class SharedPrefsSettingsRepository(context: Context) : SettingsRepository {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings {
        val anchorName = prefs.getString(KEY_ANCHOR, OverlayAnchor.MIDDLE_LEFT.name)
        val anchor = if (anchorName.isNullOrEmpty()) {
            null
        } else {
            runCatching { OverlayAnchor.valueOf(anchorName) }.getOrNull()
        }
        val mode = runCatching {
            OverlayMode.valueOf(prefs.getString(KEY_MODE, OverlayMode.COMPACT.name) ?: OverlayMode.COMPACT.name)
        }.getOrDefault(OverlayMode.COMPACT)

        return AppSettings(
            overlayEnabled = prefs.getBoolean(KEY_ENABLED, false),
            overlayMode = mode,
            displayDurationSec = prefs.getInt(KEY_DURATION, AppSettings.DEFAULT_DURATION_SEC)
                .coerceIn(AppSettings.MIN_DURATION_SEC, AppSettings.MAX_DURATION_SEC),
            overlayOpacity = prefs.getFloat(KEY_OPACITY, AppSettings.DEFAULT_OPACITY)
                .coerceIn(AppSettings.MIN_OPACITY, AppSettings.MAX_OPACITY),
            anchor = anchor,
            posX = prefs.getFloat(KEY_POS_X, OverlayAnchor.MIDDLE_LEFT.fx).coerceIn(0f, 1f),
            posY = prefs.getFloat(KEY_POS_Y, OverlayAnchor.MIDDLE_LEFT.fy).coerceIn(0f, 1f),
        )
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        synchronized(this) {
            val next = transform(_settings.value)
            prefs.edit()
                .putBoolean(KEY_ENABLED, next.overlayEnabled)
                .putString(KEY_MODE, next.overlayMode.name)
                .putInt(KEY_DURATION, next.displayDurationSec)
                .putFloat(KEY_OPACITY, next.overlayOpacity)
                .putString(KEY_ANCHOR, next.anchor?.name ?: "")
                .putFloat(KEY_POS_X, next.posX)
                .putFloat(KEY_POS_Y, next.posY)
                .apply()
            _settings.value = next
        }
    }

    override fun setOverlayEnabled(enabled: Boolean) = update { it.copy(overlayEnabled = enabled) }

    override fun setOverlayMode(mode: OverlayMode) = update { it.copy(overlayMode = mode) }

    override fun setDisplayDuration(seconds: Int) = update {
        it.copy(
            displayDurationSec = seconds.coerceIn(
                AppSettings.MIN_DURATION_SEC,
                AppSettings.MAX_DURATION_SEC
            )
        )
    }

    override fun setOverlayOpacity(opacity: Float) = update {
        it.copy(overlayOpacity = opacity.coerceIn(AppSettings.MIN_OPACITY, AppSettings.MAX_OPACITY))
    }

    override fun setAnchor(anchor: OverlayAnchor) = update {
        it.copy(anchor = anchor, posX = anchor.fx, posY = anchor.fy)
    }

    override fun setPosition(xFraction: Float, yFraction: Float) = update {
        it.copy(
            anchor = null,
            posX = xFraction.coerceIn(0f, 1f),
            posY = yFraction.coerceIn(0f, 1f),
        )
    }

    override fun resetPosition() = update {
        val anchor = OverlayAnchor.MIDDLE_LEFT
        it.copy(anchor = anchor, posX = anchor.fx, posY = anchor.fy)
    }

    private companion object {
        const val PREFS = "squadchat_settings"
        const val KEY_ENABLED = "overlay_enabled"
        const val KEY_MODE = "overlay_mode"
        const val KEY_DURATION = "display_duration_sec"
        const val KEY_OPACITY = "overlay_opacity"
        const val KEY_ANCHOR = "overlay_anchor"
        const val KEY_POS_X = "overlay_pos_x"
        const val KEY_POS_Y = "overlay_pos_y"
    }
}
