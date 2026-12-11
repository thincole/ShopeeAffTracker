package com.example.shopeeafftracker.data.local

import android.content.Context
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.FinanceSettingsConfig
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
    private const val KEY_SAVED_GROUPS = "saved_account_groups_v1"
    private const val KEY_FIN_SHARE = "fin_share_percent"
    private const val KEY_FIN_PH_RATE = "fin_rate_ph"
    private const val KEY_FIN_ID_RATE = "fin_rate_id"
    private const val KEY_FIN_MY_RATE = "fin_rate_my"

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

    private fun groupSuffix(groupKey: String?): String {
        val trimmed = groupKey?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == AccountGroups.ALL_FILTER || trimmed == AccountGroups.DEFAULT_GROUP) {
            return ""
        }
        return "_g_${trimmed.hashCode()}"
    }

    fun loadSheetConfig(context: Context, groupKey: String? = null): GoogleSheetSyncConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val suffix = groupSuffix(groupKey)
        val fallbackUrl = prefs.getString(KEY_SHEET_URL, GoogleSheetSyncConfig.DEFAULT_GOOGLE_SHEET_URL)
            ?.trim()
            .orEmpty()
            .ifEmpty { GoogleSheetSyncConfig.DEFAULT_GOOGLE_SHEET_URL }
        val fallbackPass = prefs.getString(KEY_SHEET_PASS, "")?.trim().orEmpty()

        val savedUrl = if (suffix.isNotEmpty() && prefs.contains("$KEY_SHEET_URL$suffix")) {
            prefs.getString("$KEY_SHEET_URL$suffix", fallbackUrl)?.trim().orEmpty().ifEmpty { fallbackUrl }
        } else {
            fallbackUrl
        }
        val savedPass = if (suffix.isNotEmpty() && prefs.contains("$KEY_SHEET_PASS$suffix")) {
            prefs.getString("$KEY_SHEET_PASS$suffix", fallbackPass)?.trim().orEmpty()
        } else {
            fallbackPass
        }
        val onlyExisting = if (suffix.isNotEmpty() && prefs.contains("$KEY_SHEET_ONLY_EXISTING$suffix")) {
            prefs.getBoolean("$KEY_SHEET_ONLY_EXISTING$suffix", true)
        } else {
            prefs.getBoolean(KEY_SHEET_ONLY_EXISTING, true)
        }

        return GoogleSheetSyncConfig(
            sheetUrl = savedUrl,
            defaultPassword = savedPass,
            onlyExisting = onlyExisting
        )
    }

    fun saveSheetConfig(context: Context, config: GoogleSheetSyncConfig, groupKey: String? = null) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val suffix = groupSuffix(groupKey)
        prefs.edit()
            .putString("$KEY_SHEET_URL$suffix", config.sheetUrl.trim())
            .putString("$KEY_SHEET_PASS$suffix", config.defaultPassword.trim())
            .putBoolean("$KEY_SHEET_ONLY_EXISTING$suffix", config.onlyExisting)
            .apply()
    }

    fun loadSavedGroups(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_GROUPS, "").orEmpty()
        val list = raw.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != AccountGroups.ALL_FILTER }
            .distinct()
        return if (list.contains(AccountGroups.DEFAULT_GROUP)) list else listOf(AccountGroups.DEFAULT_GROUP) + list
    }

    fun saveSavedGroups(context: Context, groups: List<String>) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val cleaned = groups.map { it.trim() }
            .filter { it.isNotEmpty() && it != AccountGroups.ALL_FILTER }
            .distinct()
        val withDefault = if (cleaned.contains(AccountGroups.DEFAULT_GROUP)) cleaned else listOf(AccountGroups.DEFAULT_GROUP) + cleaned
        prefs.edit()
            .putString(KEY_SAVED_GROUPS, withDefault.joinToString("\n"))
            .apply()
    }

    fun loadFinanceSettings(context: Context): FinanceSettingsConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        fun readDouble(key: String, def: Double): Double {
            val raw = prefs.getString(key, null)?.trim()?.replace(',', '.')
            return raw?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: def
        }
        return FinanceSettingsConfig(
            sharePercent = readDouble(KEY_FIN_SHARE, 63.0).coerceIn(0.1, 100.0),
            phRateVnd = readDouble(KEY_FIN_PH_RATE, 440.0),
            idRateVnd = readDouble(KEY_FIN_ID_RATE, 1.6),
            myRateVnd = readDouble(KEY_FIN_MY_RATE, 5800.0)
        )
    }

    fun saveFinanceSettings(context: Context, config: FinanceSettingsConfig) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_FIN_SHARE, config.sharePercent.toString())
            .putString(KEY_FIN_PH_RATE, config.phRateVnd.toString())
            .putString(KEY_FIN_ID_RATE, config.idRateVnd.toString())
            .putString(KEY_FIN_MY_RATE, config.myRateVnd.toString())
            .apply()
    }
}
