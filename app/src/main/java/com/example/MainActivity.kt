package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.GoldAiApp
import com.example.ui.screens.LoginScreen
import com.example.ui.theme.GoldAiTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.GoldAiViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Required: Configure Firebase App Check with launch intent before UI, ViewModels, or AI calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#060A13")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#0E1525")),
        )

        setContent {
            GoldAiTheme {
                val authViewModel: AuthViewModel = viewModel()
                val authState by authViewModel.uiState.collectAsStateWithLifecycle()

                if (!authState.isAuthenticated) {
                    LoginScreen(
                        uiState = authState,
                        onLogin = authViewModel::submit,
                        onClearError = authViewModel::clearError,
                    )
                } else {
                    val sessionKey = authState.activeUsername ?: "authenticated"
                    key(sessionKey) {
                        val chartViewModel: GoldAiViewModel = viewModel(key = "chart_$sessionKey")
                        GoldAiApp(
                            viewModel = chartViewModel,
                            onLogout = authViewModel::logout,
                        )
                    }
                }
            }
        }
    }
}
