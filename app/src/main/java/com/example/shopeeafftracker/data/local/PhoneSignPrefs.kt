package com.example.shopeeafftracker.data.local

import android.content.Context
import com.example.shopeeafftracker.data.model.PhoneSignConfig

object PhoneSignPrefs {
    private const val PREF_NAME = "phonesign_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_URL = "base_url"
    private const val KEY_API_KEY = "api_key"

    fun load(context: Context): PhoneSignConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return PhoneSignConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            baseUrl = prefs.getString(KEY_URL, "https://sign.aptm.io.vn")
                ?.trim()
                .orEmpty()
                .ifEmpty { "https://sign.aptm.io.vn" },
            apiKey = prefs.getString(KEY_API_KEY, "ThinAPTM")
                ?.trim()
                .orEmpty()
        )
    }

    fun save(context: Context, config: PhoneSignConfig) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putString(KEY_URL, config.baseUrl.trim())
            .putString(KEY_API_KEY, config.apiKey.trim())
            .apply()
    }
}
