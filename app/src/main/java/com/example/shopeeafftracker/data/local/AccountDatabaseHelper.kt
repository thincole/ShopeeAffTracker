package com.example.shopeeafftracker.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.AuthType
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion

class AccountDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "shopee_accounts.db"
        private const val DATABASE_VERSION = 9

        private const val TABLE_ACCOUNTS = "shopee_accounts"
        private const val COLUMN_ID = "id"
        private const val COLUMN_NAME = "name"
        private const val COLUMN_COOKIE = "cookie_or_token"
        private const val COLUMN_REGION = "region"
        private const val COLUMN_GROUP_NAME = "group_name"
        private const val COLUMN_LOGIN_USERNAME = "login_username"
        private const val COLUMN_LOGIN_PASSWORD = "login_password"
        private const val COLUMN_APP_ID = "app_id"
        private const val COLUMN_APP_SECRET = "app_secret"
        private const val COLUMN_AUTH_TYPE = "auth_type"
        private const val COLUMN_STATUS = "status"
        private const val COLUMN_LAST_UPDATED = "last_updated"
        private const val COLUMN_MANUAL_COMMISSION = "manual_commission"
        private const val COLUMN_MANUAL_CLICKS = "manual_clicks"
        private const val COLUMN_MANUAL_ORDERS = "manual_orders"
        private const val COLUMN_VIDEO_COUNT = "video_count"

        private const val TABLE_DAILY_REPORTS = "daily_reports"
        private const val COLUMN_R_ID = "id"
        private const val COLUMN_R_ACCOUNT_ID = "account_id"
        private const val COLUMN_R_DATE = "report_date"
        private const val COLUMN_R_COMMISSION = "total_commission"
        private const val COLUMN_R_CLICKS = "click_count"
        private const val COLUMN_R_ORDERS = "order_count"
        private const val COLUMN_R_ITEMS_SOLD = "items_sold"
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createAccountsTable = """
            CREATE TABLE IF NOT EXISTS $TABLE_ACCOUNTS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_NAME TEXT NOT NULL,
                $COLUMN_COOKIE TEXT NOT NULL,
                $COLUMN_REGION TEXT DEFAULT 'VN',
                $COLUMN_GROUP_NAME TEXT DEFAULT 'Mặc định',
                $COLUMN_LOGIN_USERNAME TEXT DEFAULT '',
                $COLUMN_LOGIN_PASSWORD TEXT DEFAULT '',
                $COLUMN_APP_ID TEXT,
                $COLUMN_APP_SECRET TEXT,
                $COLUMN_AUTH_TYPE TEXT,
                $COLUMN_STATUS TEXT,
                $COLUMN_LAST_UPDATED TEXT,
                $COLUMN_MANUAL_COMMISSION INTEGER,
                $COLUMN_MANUAL_CLICKS INTEGER,
                $COLUMN_MANUAL_ORDERS INTEGER,
                $COLUMN_VIDEO_COUNT INTEGER
            )
        """.trimIndent()
        db.execSQL(createAccountsTable)

        val createReportsTable = """
            CREATE TABLE IF NOT EXISTS $TABLE_DAILY_REPORTS (
                $COLUMN_R_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_R_ACCOUNT_ID INTEGER NOT NULL,
                $COLUMN_R_DATE TEXT NOT NULL,
                $COLUMN_R_COMMISSION INTEGER NOT NULL,
                $COLUMN_R_CLICKS INTEGER NOT NULL,
                $COLUMN_R_ORDERS INTEGER NOT NULL,
                $COLUMN_R_ITEMS_SOLD INTEGER DEFAULT 0,
                UNIQUE($COLUMN_R_ACCOUNT_ID, $COLUMN_R_DATE) ON CONFLICT REPLACE
            )
        """.trimIndent()
        db.execSQL(createReportsTable)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        try {
            db.execSQL("ALTER TABLE $TABLE_ACCOUNTS ADD COLUMN $COLUMN_REGION TEXT DEFAULT 'VN'")
        } catch (_: Exception) {}
        try {
            db.execSQL("ALTER TABLE $TABLE_ACCOUNTS ADD COLUMN $COLUMN_VIDEO_COUNT INTEGER")
        } catch (_: Exception) {}
        try {
            db.execSQL("ALTER TABLE $TABLE_ACCOUNTS ADD COLUMN $COLUMN_LOGIN_USERNAME TEXT DEFAULT ''")
        } catch (_: Exception) {}
        try {
            db.execSQL("ALTER TABLE $TABLE_ACCOUNTS ADD COLUMN $COLUMN_LOGIN_PASSWORD TEXT DEFAULT ''")
        } catch (_: Exception) {}
        try {
            db.execSQL("ALTER TABLE $TABLE_ACCOUNTS ADD COLUMN $COLUMN_GROUP_NAME TEXT DEFAULT 'Mặc định'")
        } catch (_: Exception) {}
    }

    fun getAllAccounts(): List<ShopeeAccount> {
        val list = mutableListOf<ShopeeAccount>()
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_ACCOUNTS ORDER BY $COLUMN_ID ASC", null)

        if (cursor.moveToFirst()) {
            do {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ID))
                val name = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_NAME))
                val cookie = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_COOKIE))
                val regionStr = try {
                    cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_REGION)) ?: "VN"
                } catch (_: Exception) {
                    "VN"
                }
                val groupName = try {
                    val idx = cursor.getColumnIndex(COLUMN_GROUP_NAME)
                    val raw = if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx)?.trim().orEmpty() else ""
                    raw.ifEmpty { AccountGroups.DEFAULT_GROUP }
                } catch (_: Exception) {
                    AccountGroups.DEFAULT_GROUP
                }
                val loginUser = try {
                    val idx = cursor.getColumnIndex(COLUMN_LOGIN_USERNAME)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) ?: "" else ""
                } catch (_: Exception) {
                    ""
                }
                val loginPass = try {
                    val idx = cursor.getColumnIndex(COLUMN_LOGIN_PASSWORD)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) ?: "" else ""
                } catch (_: Exception) {
                    ""
                }
                val appId = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_APP_ID)) ?: ""
                val appSecret = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_APP_SECRET)) ?: ""
                val authTypeStr = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_AUTH_TYPE)) ?: AuthType.COOKIE.name
                val status = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_STATUS)) ?: "Hoạt động"
                val lastUpdated = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_LAST_UPDATED)) ?: ""
                val videoCount: Int? = try {
                    val vcIdx = cursor.getColumnIndex(COLUMN_VIDEO_COUNT)
                    if (vcIdx >= 0 && !cursor.isNull(vcIdx)) cursor.getInt(vcIdx) else null
                } catch (_: Exception) {
                    null
                }

                val region = try { ShopeeRegion.valueOf(regionStr) } catch (_: Exception) { ShopeeRegion.VN }
                val authType = try { AuthType.valueOf(authTypeStr) } catch (_: Exception) { AuthType.COOKIE }

                list.add(
                    ShopeeAccount(
                        id = id,
                        name = name,
                        cookieOrToken = cookie,
                        region = region,
                        groupName = groupName,
                        loginUsername = loginUser,
                        loginPassword = loginPass,
                        appId = appId,
                        appSecret = appSecret,
                        authType = authType,
                        status = status,
                        lastUpdated = lastUpdated,
                        videoCount = videoCount
                    )
                )
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }

    fun getAccountById(accountId: Long): ShopeeAccount? {
        return getAllAccounts().firstOrNull { it.id == accountId }
    }

    fun insertAccount(account: ShopeeAccount): Long {
        val db = writableDatabase
        val targetGroup = account.groupName.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }

        val cursor = db.rawQuery(
            "SELECT $COLUMN_ID, $COLUMN_COOKIE, $COLUMN_LOGIN_USERNAME, $COLUMN_LOGIN_PASSWORD FROM $TABLE_ACCOUNTS WHERE $COLUMN_NAME = ? AND $COLUMN_REGION = ? AND COALESCE(NULLIF(TRIM($COLUMN_GROUP_NAME), ''), ?) = ? LIMIT 1",
            arrayOf(account.name, account.region.name, AccountGroups.DEFAULT_GROUP, targetGroup)
        )
        var existingId: Long? = null
        var existingCookie = ""
        var existingUser = ""
        var existingPass = ""
        if (cursor.moveToFirst()) {
            existingId = cursor.getLong(0)
            existingCookie = cursor.getString(1) ?: ""
            existingUser = cursor.getString(2) ?: ""
            existingPass = cursor.getString(3) ?: ""
        }
        cursor.close()

        val resolvedCookie = account.cookieOrToken.ifBlank { existingCookie }
        val resolvedUser = account.loginUsername.ifBlank { existingUser }
        val resolvedPass = account.loginPassword.ifBlank { existingPass }

        val values = ContentValues().apply {
            put(COLUMN_NAME, account.name)
            put(COLUMN_COOKIE, resolvedCookie)
            put(COLUMN_REGION, account.region.name)
            put(COLUMN_GROUP_NAME, targetGroup)
            put(COLUMN_LOGIN_USERNAME, resolvedUser)
            put(COLUMN_LOGIN_PASSWORD, resolvedPass)
            put(COLUMN_APP_ID, account.appId)
            put(COLUMN_APP_SECRET, account.appSecret)
            put(COLUMN_AUTH_TYPE, account.authType.name)
            put(COLUMN_STATUS, account.status)
            put(COLUMN_LAST_UPDATED, account.lastUpdated)
        }

        return if (existingId != null) {
            db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(existingId.toString()))
            existingId
        } else {
            db.insert(TABLE_ACCOUNTS, null, values)
        }
    }

    fun insertAccountsBatch(accounts: List<ShopeeAccount>): Int {
        if (accounts.isEmpty()) return 0
        val db = writableDatabase
        var processedCount = 0
        db.beginTransaction()
        try {
            data class ExistingRow(val id: Long, val cookie: String, val user: String, val pass: String)
            val existingByKey = HashMap<String, ExistingRow>()
            val c = db.rawQuery(
                "SELECT $COLUMN_ID, $COLUMN_NAME, $COLUMN_REGION, $COLUMN_GROUP_NAME, $COLUMN_COOKIE, $COLUMN_LOGIN_USERNAME, $COLUMN_LOGIN_PASSWORD FROM $TABLE_ACCOUNTS",
                null
            )
            if (c.moveToFirst()) {
                do {
                    val eId = c.getLong(0)
                    val eName = c.getString(1) ?: ""
                    val eReg = c.getString(2) ?: "VN"
                    val eGrp = (c.getString(3) ?: "").trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
                    val eCookie = c.getString(4) ?: ""
                    val eUser = c.getString(5) ?: ""
                    val ePass = c.getString(6) ?: ""
                    existingByKey["$eName|$eReg|$eGrp"] = ExistingRow(eId, eCookie, eUser, ePass)
                } while (c.moveToNext())
            }
            c.close()

            for (account in accounts) {
                val targetGroup = account.groupName.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
                val key = "${account.name}|${account.region.name}|$targetGroup"
                val existing = existingByKey[key]

                val resolvedCookie = account.cookieOrToken.ifBlank { existing?.cookie ?: "" }
                val resolvedUser = account.loginUsername.ifBlank { existing?.user ?: "" }
                val resolvedPass = account.loginPassword.ifBlank { existing?.pass ?: "" }

                val values = ContentValues().apply {
                    put(COLUMN_NAME, account.name)
                    put(COLUMN_COOKIE, resolvedCookie)
                    put(COLUMN_REGION, account.region.name)
                    put(COLUMN_GROUP_NAME, targetGroup)
                    put(COLUMN_LOGIN_USERNAME, resolvedUser)
                    put(COLUMN_LOGIN_PASSWORD, resolvedPass)
                    put(COLUMN_APP_ID, account.appId)
                    put(COLUMN_APP_SECRET, account.appSecret)
                    put(COLUMN_AUTH_TYPE, account.authType.name)
                    put(COLUMN_STATUS, account.status)
                    put(COLUMN_LAST_UPDATED, account.lastUpdated)
                    if (account.videoCount != null) {
                        put(COLUMN_VIDEO_COUNT, account.videoCount)
                    }
                }

                if (existing != null) {
                    db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(existing.id.toString()))
                    existingByKey[key] = ExistingRow(existing.id, resolvedCookie, resolvedUser, resolvedPass)
                } else {
                    val insertedId = db.insert(TABLE_ACCOUNTS, null, values)
                    if (insertedId > 0) {
                        existingByKey[key] = ExistingRow(insertedId, resolvedCookie, resolvedUser, resolvedPass)
                    }
                }
                processedCount++
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            db.endTransaction()
        }
        return processedCount
    }

    fun updateAccount(account: ShopeeAccount) {
        val db = writableDatabase
        val targetGroup = account.groupName.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
        val values = ContentValues().apply {
            put(COLUMN_NAME, account.name)
            put(COLUMN_COOKIE, account.cookieOrToken)
            put(COLUMN_REGION, account.region.name)
            put(COLUMN_GROUP_NAME, targetGroup)
            put(COLUMN_LOGIN_USERNAME, account.loginUsername)
            put(COLUMN_LOGIN_PASSWORD, account.loginPassword)
            put(COLUMN_APP_ID, account.appId)
            put(COLUMN_APP_SECRET, account.appSecret)
            put(COLUMN_AUTH_TYPE, account.authType.name)
            put(COLUMN_STATUS, account.status)
            put(COLUMN_LAST_UPDATED, account.lastUpdated)
        }
        db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(account.id.toString()))
    }

    fun renameGroup(oldName: String, newName: String): Int {
        val oldTrim = oldName.trim()
        val newTrim = newName.trim()
        if (oldTrim.isEmpty() || newTrim.isEmpty() || oldTrim == newTrim) return 0
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_GROUP_NAME, newTrim)
        }
        return db.update(
            TABLE_ACCOUNTS,
            values,
            "COALESCE(NULLIF(TRIM($COLUMN_GROUP_NAME), ''), ?) = ?",
            arrayOf(AccountGroups.DEFAULT_GROUP, oldTrim)
        )
    }

    fun deleteGroupMoveToTarget(groupName: String, fallbackGroup: String): Int {
        val trimmed = groupName.trim()
        val target = fallbackGroup.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
        if (trimmed.isEmpty() || trimmed == target) return 0
        return renameGroup(trimmed, target)
    }

    fun moveAccountsToGroup(accountIds: Collection<Long>, targetGroup: String): Int {
        if (accountIds.isEmpty()) return 0
        val cleanGroup = targetGroup.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
        val db = writableDatabase
        var moved = 0
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put(COLUMN_GROUP_NAME, cleanGroup)
            }
            for (id in accountIds) {
                moved += db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            db.endTransaction()
        }
        return moved
    }

    fun deleteAccountsBatch(accountIds: Collection<Long>): Int {
        if (accountIds.isEmpty()) return 0
        val db = writableDatabase
        var deleted = 0
        db.beginTransaction()
        try {
            for (id in accountIds) {
                val idStr = id.toString()
                deleted += db.delete(TABLE_ACCOUNTS, "$COLUMN_ID = ?", arrayOf(idStr))
                db.delete(TABLE_DAILY_REPORTS, "$COLUMN_R_ACCOUNT_ID = ?", arrayOf(idStr))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            db.endTransaction()
        }
        return deleted
    }

    fun updateAccountCookie(accountId: Long, newCookie: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_COOKIE, newCookie)
            put(COLUMN_STATUS, "Hoạt động")
        }
        db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(accountId.toString()))
    }

    /**
     * Batch-update ONLY loginUsername & loginPassword by account ID.
     * Never alters existing cookies, region, videoCount, or daily reports.
     */
    fun updateAccountCredentialsBatch(updates: List<Triple<Long, String, String>>): Int {
        if (updates.isEmpty()) return 0
        val db = writableDatabase
        var updated = 0
        db.beginTransaction()
        try {
            for ((accountId, username, password) in updates) {
                val values = ContentValues().apply {
                    put(COLUMN_LOGIN_USERNAME, username)
                    put(COLUMN_LOGIN_PASSWORD, password)
                }
                updated += db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(accountId.toString()))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            db.endTransaction()
        }
        return updated
    }

    fun updateAccountVideoCount(accountId: Long, videoCount: Int) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_VIDEO_COUNT, videoCount)
        }
        db.update(TABLE_ACCOUNTS, values, "$COLUMN_ID = ?", arrayOf(accountId.toString()))
    }

    fun deleteAccount(accountId: Long) {
        val db = writableDatabase
        db.delete(TABLE_ACCOUNTS, "$COLUMN_ID = ?", arrayOf(accountId.toString()))
        db.delete(TABLE_DAILY_REPORTS, "$COLUMN_R_ACCOUNT_ID = ?", arrayOf(accountId.toString()))
    }

    fun getDailyReport(accountId: Long, accountName: String, reportDate: String): AccountCommissionDetail? {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT * FROM $TABLE_DAILY_REPORTS WHERE $COLUMN_R_ACCOUNT_ID = ? AND $COLUMN_R_DATE = ?",
            arrayOf(accountId.toString(), reportDate)
        )

        var result: AccountCommissionDetail? = null
        if (cursor.moveToFirst()) {
            val commission = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_R_COMMISSION))
            val clicks = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_R_CLICKS))
            val orders = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_R_ORDERS))
            val itemsSold = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_R_ITEMS_SOLD))

            result = AccountCommissionDetail(
                accountId = accountId,
                accountName = accountName,
                reportDate = reportDate,
                totalCommission = commission,
                reconciledPayment = 0L,
                clickCount = clicks,
                orderCount = orders,
                itemsSoldCount = itemsSold,
                status = "Thành công"
            )
        }
        cursor.close()
        return result
    }

    fun saveDailyReport(accountId: Long, reportDate: String, commission: Long, clicks: Int, orders: Int, itemsSold: Int = 0) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_R_ACCOUNT_ID, accountId)
            put(COLUMN_R_DATE, reportDate)
            put(COLUMN_R_COMMISSION, commission)
            put(COLUMN_R_CLICKS, clicks)
            put(COLUMN_R_ORDERS, orders)
            put(COLUMN_R_ITEMS_SOLD, itemsSold)
        }
        db.insertWithOnConflict(TABLE_DAILY_REPORTS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    data class StoredDailyReport(
        val accountId: Long,
        val reportDate: String,
        val totalCommission: Long,
        val clickCount: Int,
        val orderCount: Int,
        val itemsSold: Int
    )

    fun getAllDailyReports(): List<StoredDailyReport> {
        val list = ArrayList<StoredDailyReport>()
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_DAILY_REPORTS", null)
        if (cursor.moveToFirst()) {
            do {
                list.add(
                    StoredDailyReport(
                        accountId = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_R_ACCOUNT_ID)),
                        reportDate = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_R_DATE)) ?: "",
                        totalCommission = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_R_COMMISSION)),
                        clickCount = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_R_CLICKS)),
                        orderCount = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_R_ORDERS)),
                        itemsSold = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_R_ITEMS_SOLD))
                    )
                )
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }

    fun saveDailyReportsBatch(reports: List<StoredDailyReport>): Int {
        if (reports.isEmpty()) return 0
        val db = writableDatabase
        var saved = 0
        db.beginTransaction()
        val stmt = db.compileStatement(
            "INSERT OR REPLACE INTO $TABLE_DAILY_REPORTS (" +
                "$COLUMN_R_ACCOUNT_ID, $COLUMN_R_DATE, $COLUMN_R_COMMISSION, $COLUMN_R_CLICKS, $COLUMN_R_ORDERS, $COLUMN_R_ITEMS_SOLD" +
                ") VALUES (?, ?, ?, ?, ?, ?)"
        )
        try {
            for (r in reports) {
                if (r.reportDate.isBlank()) continue
                stmt.clearBindings()
                stmt.bindLong(1, r.accountId)
                stmt.bindString(2, r.reportDate)
                stmt.bindLong(3, r.totalCommission)
                stmt.bindLong(4, r.clickCount.toLong())
                stmt.bindLong(5, r.orderCount.toLong())
                stmt.bindLong(6, r.itemsSold.toLong())
                stmt.executeInsert()
                saved++
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            stmt.close()
            db.endTransaction()
        }
        return saved
    }

    fun updateDailyReportClicks(accountId: Long, reportDate: String, clicks: Int) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_R_CLICKS, clicks)
        }
        val rows = db.update(
            TABLE_DAILY_REPORTS,
            values,
            "$COLUMN_R_ACCOUNT_ID = ? AND $COLUMN_R_DATE = ?",
            arrayOf(accountId.toString(), reportDate)
        )
        if (rows == 0 && clicks > 0) {
            saveDailyReport(accountId, reportDate, 0L, clicks, 0, 0)
        }
    }
}
