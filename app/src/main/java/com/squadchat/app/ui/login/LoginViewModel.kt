package com.squadchat.app.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squadchat.app.core.model.SQUAD_PIN_LENGTH
import com.squadchat.app.core.repository.AuthFailureReason
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.AuthResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val username: String = "",
    val pin: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val errorField: AuthFailureReason? = null,
)

class LoginViewModel(private val authRepository: AuthRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onUsernameChange(value: String) {
        val cleaned = value.filter { it.isLetterOrDigit() || it == '_' }.take(20)
        _uiState.update { it.copy(username = cleaned, error = null, errorField = null) }
    }

    fun onPinChange(value: String) {
        val digits = value.filter { it.isDigit() }.take(SQUAD_PIN_LENGTH)
        _uiState.update { it.copy(pin = digits, error = null, errorField = null) }
    }

    fun submit() {
        val state = _uiState.value
        if (state.isLoading) return

        val username = state.username.trim()
        if (username.isEmpty()) {
            _uiState.update {
                it.copy(
                    error = "Enter your squad username.",
                    errorField = AuthFailureReason.INVALID_USERNAME,
                )
            }
            return
        }
        if (state.pin.length != SQUAD_PIN_LENGTH) {
            _uiState.update {
                it.copy(
                    error = "Enter the 4-digit squad PIN.",
                    errorField = AuthFailureReason.INVALID_PIN,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, errorField = null) }
            try {
                when (val result = authRepository.signIn(username, state.pin)) {
                    is AuthResult.Success -> {
                        // The root observes the session and swaps to the main screens.
                        _uiState.update { it.copy(isLoading = false, pin = "") }
                    }

                    is AuthResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                error = result.message,
                                errorField = result.reason,
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Could not sign in right now. Try again.",
                        errorField = AuthFailureReason.NETWORK,
                    )
                }
            }
        }
    }
}
