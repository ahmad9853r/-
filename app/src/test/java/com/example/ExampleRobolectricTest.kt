package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Candle
import com.example.data.model.MarketInfo
import com.example.data.model.MarketStatus
import com.example.data.model.MarketStatusType
import com.example.data.model.Timeframe
import com.example.ui.screens.ChartScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.theme.GoldAiTheme
import com.example.ui.viewmodel.AuthUiState
import com.example.ui.viewmodel.GoldAiUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name matches new branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("اوپن", appName)
    }

    @Test
    fun `chart screen displays all three timeframes and live price`() {
        val now = System.currentTimeMillis()
        val candles = List(40) { i ->
            val open = 3300.0 + i * 0.5
            Candle(
                openTimeMs = now - (40 - i) * 60_000L,
                closeTimeMs = now - (39 - i) * 60_000L,
                open = open,
                high = open + 1.2,
                low = open - 0.8,
                close = open + 0.6,
                volume = 25.0,
                tradeCount = 12,
            )
        }
        val state = GoldAiUiState(
            selectedTimeframe = Timeframe.M15,
            verifiedSymbol = "xyz:GOLD",
            marketInfo = MarketInfo(
                symbol = "xyz:GOLD",
                dexName = "xyz",
                displayName = "GOLD",
                szDecimals = 3,
                maxLeverage = 25,
                markPrice = 3320.6,
                midPrice = 3320.5,
                oraclePrice = 3320.2,
                prevDayPrice = 3300.0,
                dayNotionalVolume = 5_000_000.0,
                openInterest = 1000.0,
                fundingRate = 0.00001,
                lastUpdatedMs = now,
            ),
            candles = candles,
            isLoading = false,
            isOnline = true,
            marketStatus = MarketStatus(
                type = MarketStatusType.LIVE,
                titleFa = "بازار زنده",
                detailFa = "فعال",
                lastPrice = 3320.6,
                lastUpdateMs = now,
            ),
        )

        composeTestRule.setContent {
            GoldAiTheme {
                ChartScreen(
                    uiState = state,
                    onSelectTimeframe = {},
                    onRetry = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("live_price_text").assertIsDisplayed()
        composeTestRule.onNodeWithTag("timeframe_btn_1m").assertIsDisplayed()
        composeTestRule.onNodeWithTag("timeframe_btn_3m").assertIsDisplayed()
        composeTestRule.onNodeWithTag("timeframe_btn_15m").assertIsDisplayed()
        composeTestRule.onNodeWithTag("candlestick_chart_canvas").assertIsDisplayed()
    }

    @Test
    fun `login screen displays only username password and submit button`() {
        composeTestRule.setContent {
            GoldAiTheme {
                LoginScreen(
                    uiState = AuthUiState(
                        isCheckingAuth = false,
                        isCredentialsSet = true,
                        isAuthenticated = false,
                        savedUsername = "hiddenuser",
                    ),
                    onLogin = { _, _, _ -> },
                    onClearError = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("login_username_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("login_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("login_remember_me_checkbox").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("login_submit_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("login_reset_button").assertDoesNotExist()
    }

    @Test
    fun `main activity launches without crashing`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals("اوپن", activity.getString(R.string.app_name))
            }
        }
    }
}
