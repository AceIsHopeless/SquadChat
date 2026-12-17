package com.squadchat.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squadchat.app.core.model.AppSettings
import com.squadchat.app.core.model.OverlayAnchor
import com.squadchat.app.core.model.OverlayMode
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.SessionState
import com.squadchat.app.core.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings

    val username: StateFlow<String> = authRepository.session
        .map { (it as? SessionState.SignedIn)?.user?.username.orEmpty() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = (authRepository.session.value as? SessionState.SignedIn)?.user?.username.orEmpty(),
        )

    private val _loggingOut = MutableStateFlow(false)
    val loggingOut: StateFlow<Boolean> = _loggingOut.asStateFlow()

    fun setOverlayEnabled(enabled: Boolean) = settingsRepository.setOverlayEnabled(enabled)

    fun setOverlayMode(mode: OverlayMode) = settingsRepository.setOverlayMode(mode)

    fun setDisplayDuration(seconds: Int) = settingsRepository.setDisplayDuration(seconds)

    fun setOverlayOpacity(opacity: Float) = settingsRepository.setOverlayOpacity(opacity)

    fun setAnchor(anchor: OverlayAnchor) = settingsRepository.setAnchor(anchor)

    fun resetPosition() = settingsRepository.resetPosition()

    fun logout() {
        if (_loggingOut.value) return
        _loggingOut.value = true
        viewModelScope.launch {
            // Turn the overlay off for the next sign-in, then clear the session.
            settingsRepository.setOverlayEnabled(false)
            try {
                authRepository.signOut()
            } finally {
                _loggingOut.value = false
            }
        }
    }
}
