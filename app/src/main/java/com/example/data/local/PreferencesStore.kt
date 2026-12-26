package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.Timeframe
import kotlinx.coroutines.flow.first

private val Context.goldAiDataStore: DataStore<Preferences> by preferencesDataStore(name = "gold_ai_prefs")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val TIMEFRAME = stringPreferencesKey("timeframe")
        val VERIFIED_SYMBOL = stringPreferencesKey("verified_symbol")
        val VERIFIED_DEX = stringPreferencesKey("verified_dex")
        val LAST_KNOWN_PRICE = stringPreferencesKey("last_known_price")
        val LAST_KNOWN_UPDATE_MS = longPreferencesKey("last_known_update_ms")
    }

    suspend fun getSelectedTimeframe(): Timeframe {
        val value = context.goldAiDataStore.data.first()[Keys.TIMEFRAME] ?: Timeframe.M15.apiValue
        return Timeframe.fromApi(value)
    }

    suspend fun setSelectedTimeframe(timeframe: Timeframe) {
        context.goldAiDataStore.edit { prefs ->
            prefs[Keys.TIMEFRAME] = timeframe.apiValue
        }
    }

    suspend fun getCachedSymbol(): Pair<String, String>? {
        val prefs = context.goldAiDataStore.data.first()
        val symbol = prefs[Keys.VERIFIED_SYMBOL] ?: return null
        val dex = prefs[Keys.VERIFIED_DEX] ?: return null
        return symbol to dex
    }

    suspend fun saveVerifiedSymbol(symbol: String, dex: String) {
        context.goldAiDataStore.edit { prefs ->
            prefs[Keys.VERIFIED_SYMBOL] = symbol
            prefs[Keys.VERIFIED_DEX] = dex
        }
    }

    suspend fun saveLastKnownPrice(price: Double, updatedAtMs: Long) {
        context.goldAiDataStore.edit { prefs ->
            prefs[Keys.LAST_KNOWN_PRICE] = price.toString()
            prefs[Keys.LAST_KNOWN_UPDATE_MS] = updatedAtMs
        }
    }

    suspend fun getLastKnownPrice(): Pair<Double, Long>? {
        val prefs = context.goldAiDataStore.data.first()
        val price = prefs[Keys.LAST_KNOWN_PRICE]?.toDoubleOrNull() ?: return null
        val updatedAt = prefs[Keys.LAST_KNOWN_UPDATE_MS] ?: 0L
        return price to updatedAt
    }
}
