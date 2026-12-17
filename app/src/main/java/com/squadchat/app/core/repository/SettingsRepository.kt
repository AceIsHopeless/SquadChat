package com.squadchat.app.core.repository

import com.squadchat.app.core.model.AppSettings
import com.squadchat.app.core.model.OverlayAnchor
import com.squadchat.app.core.model.OverlayMode
import kotlinx.coroutines.flow.StateFlow

/** Local, on-device preferences. Shared by the UI and the overlay service. */
interface SettingsRepository {
    val settings: StateFlow<AppSettings>

    fun setOverlayEnabled(enabled: Boolean)
    fun setOverlayMode(mode: OverlayMode)
    fun setDisplayDuration(seconds: Int)
    fun setOverlayOpacity(opacity: Float)
    fun setAnchor(anchor: OverlayAnchor)

    /** Save a dragged position. Clears the preset anchor. */
    fun setPosition(xFraction: Float, yFraction: Float)

    fun resetPosition()
}
