package com.example.shopeeafftracker.data.local

import android.content.Context
import com.example.shopeeafftracker.data.model.GoogleSheetSyncConfig
import com.example.shopeeafftracker.data.model.PhoneSignConfig

object PhoneSignPrefs {
    private const val PREF_NAME = "phonesign_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_URL = "base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_SHEET_URL = "gsheet_url"
    private const val KEY_SHEET_PASS = "gsheet_default_pass"
    private const val KEY_SHEET_ONLY_EXISTING = "gsheet_only_existing"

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

    fun loadSheetConfig(context: Context): GoogleSheetSyncConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val savedUrl = prefs.getString(KEY_SHEET_URL, GoogleSheetSyncConfig.DEFAULT_GOOGLE_SHEET_URL)
            ?.trim()
            .orEmpty()
            .ifEmpty { GoogleSheetSyncConfig.DEFAULT_GOOGLE_SHEET_URL }
        return GoogleSheetSyncConfig(
            sheetUrl = savedUrl,
            defaultPassword = prefs.getString(KEY_SHEET_PASS, "")?.trim().orEmpty(),
            onlyExisting = prefs.getBoolean(KEY_SHEET_ONLY_EXISTING, true)
        )
    }

    fun saveSheetConfig(context: Context, config: GoogleSheetSyncConfig) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SHEET_URL, config.sheetUrl.trim())
            .putString(KEY_SHEET_PASS, config.defaultPassword.trim())
            .putBoolean(KEY_SHEET_ONLY_EXISTING, config.onlyExisting)
            .apply()
    }
}
