package jp.hotdrop.orion

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import jp.hotdrop.orion.ui.OrionRoot
import jp.hotdrop.orion.ui.authentication.AndroidBiometricAuthenticator
import jp.hotdrop.orion.ui.authentication.AuthenticationViewModel
import jp.hotdrop.orion.ui.authentication.BiometricAuthenticator
import jp.hotdrop.orion.ui.authentication.OrionSecureScreen
import jp.hotdrop.orion.ui.authentication.uistate.AuthenticationUiState
import jp.hotdrop.orion.ui.theme.OrionTheme

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val authenticationViewModel: AuthenticationViewModel by viewModels()
    private lateinit var biometricAuthenticator: BiometricAuthenticator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        biometricAuthenticator = AndroidBiometricAuthenticator(
            activity = this,
            onResult = authenticationViewModel::onAuthenticationResult,
        )
        authenticationViewModel.onAppLaunched()

        setContent {
            val authenticationUiState by authenticationViewModel.uiState.collectAsStateWithLifecycle()

            OrionTheme {
                OrionSecureScreen(
                    uiState = authenticationUiState,
                    onAuthenticationRequested = {
                        if (authenticationViewModel.requestAuthentication()) {
                            biometricAuthenticator.authenticate()
                        }
                    },
                    onUnlockAnimationFinished = authenticationViewModel::completeUnlockAnimation,
                    onOpenSecuritySettings = ::openSecuritySettings,
                    onClose = ::finish,
                ) {
                    OrionRoot(unlocked = authenticationUiState == AuthenticationUiState.Unlocked)
                }
            }
        }
    }

    /**
     * 端末で設定画面を起動できない場合も認証画面に留め、手動設定へ案内する。
     */
    private fun openSecuritySettings() {
        try {
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            authenticationViewModel.onSecuritySettingsOpenFailed()
        } catch (_: SecurityException) {
            authenticationViewModel.onSecuritySettingsOpenFailed()
        }
    }
}
