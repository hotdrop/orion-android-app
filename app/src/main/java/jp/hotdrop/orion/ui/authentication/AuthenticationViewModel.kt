package jp.hotdrop.orion.ui.authentication

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import jp.hotdrop.orion.ui.authentication.uistate.AuthenticationRecoveryAction
import jp.hotdrop.orion.ui.authentication.uistate.AuthenticationUiState
import jp.hotdrop.orion.ui.authentication.uistate.BiometricAuthenticationResult
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltViewModel
class AuthenticationViewModel @Inject constructor() : ViewModel() {
    private val mutableUiState = MutableStateFlow<AuthenticationUiState>(AuthenticationUiState.Locked)
    val uiState: StateFlow<AuthenticationUiState> = mutableUiState.asStateFlow()

    fun onAppLaunched() {
        if (mutableUiState.value == AuthenticationUiState.Locked) {
            mutableUiState.value = AuthenticationUiState.Booting
        }
    }

    fun requestAuthentication(): Boolean {
        val canRequest = when (mutableUiState.value) {
            AuthenticationUiState.Booting,
            is AuthenticationUiState.Error -> true
            else -> false
        }
        if (canRequest) {
            mutableUiState.value = AuthenticationUiState.Authenticating()
        }
        return canRequest
    }

    fun onAuthenticationResult(result: BiometricAuthenticationResult) {
        mutableUiState.value = when (result) {
            BiometricAuthenticationResult.Success -> AuthenticationUiState.AccessGranted
            BiometricAuthenticationResult.AttemptFailed -> {
                val attempts = (mutableUiState.value as? AuthenticationUiState.Authenticating)
                    ?.failedAttempts
                    ?: 0
                AuthenticationUiState.Authenticating(failedAttempts = attempts + 1)
            }
            BiometricAuthenticationResult.DeviceSecurityRequired -> AuthenticationUiState.Error(
                title = "SECURITY PROFILE REQUIRED",
                message = "生体認証または画面ロックを端末に設定してください。",
                recoveryAction = AuthenticationRecoveryAction.OpenSecuritySettings,
            )
            is BiometricAuthenticationResult.Canceled -> AuthenticationUiState.Error(
                title = "ACCESS ABORTED",
                message = result.message,
                recoveryAction = AuthenticationRecoveryAction.Retry,
            )
            is BiometricAuthenticationResult.Unavailable -> AuthenticationUiState.Error(
                title = "AUTHENTICATION OFFLINE",
                message = result.message,
                recoveryAction = AuthenticationRecoveryAction.Retry,
            )
        }
    }

    /** 手動で画面ロックを設定して戻った後も、解除には端末認証を必要とする。 */
    fun onSecuritySettingsOpenFailed() {
        mutableUiState.value = AuthenticationUiState.Error(
            title = "SETTINGS UNAVAILABLE",
            message = "設定を開けません。端末の「設定」で画面ロックを設定し、認証を再試行してください。",
            recoveryAction = AuthenticationRecoveryAction.Retry,
        )
    }

    fun completeUnlockAnimation() {
        if (mutableUiState.value == AuthenticationUiState.AccessGranted) {
            mutableUiState.value = AuthenticationUiState.Unlocked
        }
    }
}
