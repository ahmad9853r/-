package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AuthResult
import com.example.data.local.LocalAuthStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val isCheckingAuth: Boolean = true,
    val isCredentialsSet: Boolean = false,
    val isAuthenticated: Boolean = false,
    val isSubmitting: Boolean = false,
    val savedUsername: String? = null,
    val activeUsername: String? = null,
    val errorMessageFa: String? = null,
    val lockoutRemainingSec: Long = 0L,
)

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val authStore = LocalAuthStore(application.applicationContext)

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var lockoutTickerJob: Job? = null

    init {
        viewModelScope.launch {
            val hasCreds = authStore.hasCredentials()
            val storedUsername = authStore.getStoredUsername()
            val sessionActive = authStore.isSessionActive()
            val remaining = authStore.getLockoutRemainingSec()
            _uiState.update {
                it.copy(
                    isCheckingAuth = false,
                    isCredentialsSet = hasCreds,
                    isAuthenticated = sessionActive,
                    savedUsername = storedUsername,
                    activeUsername = if (sessionActive) storedUsername else null,
                    lockoutRemainingSec = remaining,
                )
            }
            if (!sessionActive && remaining > 0L) startLockoutTicker()
        }
    }

    fun submit(username: String, password: String, rememberSession: Boolean) {
        if (_uiState.value.isSubmitting || _uiState.value.lockoutRemainingSec > 0L) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessageFa = null) }
            when (val result = authStore.verifyCredentials(username, password, rememberSession)) {
                is AuthResult.Success -> {
                    lockoutTickerJob?.cancel()
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            isCredentialsSet = true,
                            isAuthenticated = true,
                            savedUsername = result.username,
                            activeUsername = result.username,
                            errorMessageFa = null,
                            lockoutRemainingSec = 0L,
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessageFa = result.messageFa,
                            lockoutRemainingSec = result.lockoutRemainingSec,
                        )
                    }
                    if (result.lockoutRemainingSec > 0L) startLockoutTicker()
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            authStore.clearSession()
            _uiState.update {
                it.copy(
                    isAuthenticated = false,
                    activeUsername = null,
                    errorMessageFa = null,
                )
            }
        }
    }

    fun clearError() {
        if (_uiState.value.errorMessageFa != null) {
            _uiState.update { it.copy(errorMessageFa = null) }
        }
    }

    private fun startLockoutTicker() {
        lockoutTickerJob?.cancel()
        lockoutTickerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val remaining = authStore.getLockoutRemainingSec()
                _uiState.update {
                    it.copy(
                        lockoutRemainingSec = remaining,
                        errorMessageFa = if (remaining > 0L) {
                            "تلاش‌های ناموفق زیاد بود. لطفاً $remaining ثانیه صبر کنید."
                        } else {
                            null
                        },
                    )
                }
                if (remaining <= 0L) break
            }
        }
    }
}
