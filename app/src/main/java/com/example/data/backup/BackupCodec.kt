package com.example.data.backup

import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CreditCardEntity
import com.example.data.local.DepositEntity
import com.example.data.local.SavingsMovementEntity
import com.example.data.local.TransactionEntity
import org.json.JSONArray
import org.json.JSONObject

data class BackupSnapshot(
    val schemaVersion: Int = BackupCodec.CURRENT_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val appVersionName: String = "",
    val appVersionCode: Int = 0,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val creditCards: List<CreditCardEntity>,
    val deposits: List<DepositEntity>,
    val savingsMovements: List<SavingsMovementEntity> = emptyList(),
    val creditRemindersEnabled: Boolean = true,
    val depositRemindersEnabled: Boolean = true
)

/**
 * Versioned JSON serializer/deserializer for full local backups of finnace.
 * Designed for forward/backward compatibility across seamless in-place updates.
 */
object BackupCodec {

    const val FORMAT_APP_ID = "finnace"
    const val CURRENT_SCHEMA_VERSION = 4

    fun encode(snapshot: BackupSnapshot): String {
        val root = JSONObject().apply {
            put("app", FORMAT_APP_ID)
            put("schemaVersion", snapshot.schemaVersion)
            put("exportedAtMillis", snapshot.exportedAtMillis)
            put("appVersionName", snapshot.appVersionName)
            put("appVersionCode", snapshot.appVersionCode)
            put(
                "preferences",
                JSONObject().apply {
                    put("creditRemindersEnabled", snapshot.creditRemindersEnabled)
                    put("depositRemindersEnabled", snapshot.depositRemindersEnabled)
                }
            )
            put(
                "accounts",
                JSONArray().apply {
                    snapshot.accounts.forEach { acc ->
                        put(
                            JSONObject().apply {
                                put("id", acc.id)
                                put("name", acc.name)
                                put("bankName", acc.bankName)
                                put("type", acc.type)
                                put("balanceKopecks", acc.balanceKopecks)
                                put("colorHex", acc.colorHex)
                                put("isArchived", acc.isArchived)
                                put("createdAt", acc.createdAt)
                            }
                        )
                    }
                }
            )
            put(
                "categories",
                JSONArray().apply {
                    snapshot.categories.forEach { cat ->
                        put(
                            JSONObject().apply {
                                put("id", cat.id)
                                put("name", cat.name)
                                put("type", cat.type)
                                put("iconKey", cat.iconKey)
                                put("colorHex", cat.colorHex)
                                put("isCustom", cat.isCustom)
                            }
                        )
                    }
                }
            )
            put(
                "transactions",
                JSONArray().apply {
                    snapshot.transactions.forEach { tx ->
                        put(
                            JSONObject().apply {
                                put("id", tx.id)
                                put("type", tx.type)
                                put("amountKopecks", tx.amountKopecks)
                                put("accountId", tx.accountId)
                                putNullableLong("targetAccountId", tx.targetAccountId)
                                putNullableLong("categoryId", tx.categoryId)
                                put("timestampMillis", tx.timestampMillis)
                                put("note", tx.note)
                                putNullableLong("prevCardAccountId", tx.prevCardAccountId)
                                put("prevCardGraceChanged", tx.prevCardGraceChanged)
                                putNullableLong("prevCardGraceStartEpochDay", tx.prevCardGraceStartEpochDay)
                                put("prevCardMinPayChanged", tx.prevCardMinPayChanged)
                                putNullableLong("prevCardMinPayEpochDay", tx.prevCardMinPayEpochDay)
                            }
                        )
                    }
                }
            )
            put(
                "creditCards",
                JSONArray().apply {
                    snapshot.creditCards.forEach { card ->
                        put(
                            JSONObject().apply {
                                put("id", card.id)
                                put("accountId", card.accountId)
                                put("bankName", card.bankName)
                                put("cardName", card.cardName)
                                put("creditLimitKopecks", card.creditLimitKopecks)
                                put("currentDebtKopecks", card.currentDebtKopecks)
                                put("graceMode", card.graceMode)
                                put("graceDays", card.graceDays)
                                put("statementDay", card.statementDay)
                                put("paymentPeriodDays", card.paymentPeriodDays)
                                putNullableLong("graceStartEpochDay", card.graceStartEpochDay)
                                put("minPaymentDay", card.minPaymentDay)
                                put("minPaymentPercentBps", card.minPaymentPercentBps)
                                put("remindersEnabled", card.remindersEnabled)
                                putNullableLong("lastMinPaymentEpochDay", card.lastMinPaymentEpochDay)
                                put("colorHex", card.colorHex)
                            }
                        )
                    }
                }
            )
            put(
                "deposits",
                JSONArray().apply {
                    snapshot.deposits.forEach { dep ->
                        put(
                            JSONObject().apply {
                                put("id", dep.id)
                                put("bankName", dep.bankName)
                                put("title", dep.title)
                                put("ownerLabel", dep.ownerLabel)
                                put("principalKopecks", dep.principalKopecks)
                                put("annualRateBps", dep.annualRateBps)
                                put("startEpochDay", dep.startEpochDay)
                                put("endEpochDay", dep.endEpochDay)
                                put("payoutMode", dep.payoutMode)
                                put("note", dep.note)
                                put("notify7Days", dep.notify7Days)
                                put("notify3Days", dep.notify3Days)
                                put("notify1Day", dep.notify1Day)
                                put("notifyOnDay", dep.notifyOnDay)
                                put("isClosed", dep.isClosed)
                                put("productType", dep.productType)
                                put("payoutDay", dep.payoutDay)
                                putNullableInt("promoRateBps", dep.promoRateBps)
                                putNullableLong("promoEndEpochDay", dep.promoEndEpochDay)
                                put("capitalizationEnabled", dep.capitalizationEnabled)
                                putNullableLong("plannedEndEpochDay", dep.plannedEndEpochDay)
                                put("excludeFromLiquidityBuffer", dep.excludeFromLiquidityBuffer)
                            }
                        )
                    }
                }
            )
            put(
                "savingsMovements",
                JSONArray().apply {
                    snapshot.savingsMovements.forEach { mov ->
                        put(
                            JSONObject().apply {
                                put("id", mov.id)
                                put("depositId", mov.depositId)
                                put("amountDeltaKopecks", mov.amountDeltaKopecks)
                                put("epochDay", mov.epochDay)
                                put("note", mov.note)
                                put("createdAt", mov.createdAt)
                            }
                        )
                    }
                }
            )
        }
        return root.toString(2)
    }

    fun decode(rawJson: String): Result<BackupSnapshot> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Файл резервной копии пуст" }
        val root = JSONObject(trimmed)
        val appId = root.optString("app", "")
        require(appId == FORMAT_APP_ID) {
            "Файл не является резервной копией finnace"
        }
        val schemaVersion = root.optInt("schemaVersion", 1)
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "Резервная копия создана в более новой версии finnace (схема v$schemaVersion). Сначала обновите приложение."
        }

        val prefsObj = root.optJSONObject("preferences")
        val creditRem = prefsObj?.optBoolean("creditRemindersEnabled", true) ?: true
        val depositRem = prefsObj?.optBoolean("depositRemindersEnabled", true) ?: true

        val accounts = parseArray(root.optJSONArray("accounts")) { obj ->
            AccountEntity(
                id = obj.getLong("id"),
                name = obj.getString("name"),
                bankName = obj.optString("bankName", ""),
                type = obj.optString("type", "DEBIT"),
                balanceKopecks = obj.optLong("balanceKopecks", 0L),
                colorHex = obj.optLong("colorHex", 0xFF059669L),
                isArchived = obj.optBoolean("isArchived", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        val categories = parseArray(root.optJSONArray("categories")) { obj ->
            CategoryEntity(
                id = obj.getLong("id"),
                name = obj.getString("name"),
                type = obj.getString("type"),
                iconKey = obj.optString("iconKey", "category"),
                colorHex = obj.optLong("colorHex", 0xFF64748BL),
                isCustom = obj.optBoolean("isCustom", false)
            )
        }

        val transactions = parseArray(root.optJSONArray("transactions")) { obj ->
            TransactionEntity(
                id = obj.getLong("id"),
                type = obj.getString("type"),
                amountKopecks = obj.getLong("amountKopecks"),
                accountId = obj.getLong("accountId"),
                targetAccountId = obj.optNullableLong("targetAccountId"),
                categoryId = obj.optNullableLong("categoryId"),
                timestampMillis = obj.getLong("timestampMillis"),
                note = obj.optString("note", ""),
                prevCardAccountId = obj.optNullableLong("prevCardAccountId"),
                prevCardGraceChanged = obj.optBoolean("prevCardGraceChanged", false),
                prevCardGraceStartEpochDay = obj.optNullableLong("prevCardGraceStartEpochDay"),
                prevCardMinPayChanged = obj.optBoolean("prevCardMinPayChanged", false),
                prevCardMinPayEpochDay = obj.optNullableLong("prevCardMinPayEpochDay")
            )
        }

        val creditCards = parseArray(root.optJSONArray("creditCards")) { obj ->
            CreditCardEntity(
                id = obj.getLong("id"),
                accountId = obj.getLong("accountId"),
                bankName = obj.getString("bankName"),
                cardName = obj.getString("cardName"),
                creditLimitKopecks = obj.getLong("creditLimitKopecks"),
                currentDebtKopecks = obj.optLong("currentDebtKopecks", 0L),
                graceMode = obj.optString("graceMode", "STATEMENT_BASED"),
                graceDays = obj.optInt("graceDays", 55),
                statementDay = obj.optInt("statementDay", 1),
                paymentPeriodDays = obj.optInt("paymentPeriodDays", 25),
                graceStartEpochDay = obj.optNullableLong("graceStartEpochDay"),
                minPaymentDay = obj.optInt("minPaymentDay", 20),
                minPaymentPercentBps = obj.optInt("minPaymentPercentBps", 500),
                remindersEnabled = obj.optBoolean("remindersEnabled", true),
                lastMinPaymentEpochDay = obj.optNullableLong("lastMinPaymentEpochDay"),
                colorHex = obj.optLong("colorHex", 0xFF334155L)
            )
        }

        val deposits = parseArray(root.optJSONArray("deposits")) { obj ->
            DepositEntity(
                id = obj.getLong("id"),
                bankName = obj.getString("bankName"),
                title = obj.getString("title"),
                ownerLabel = obj.optString("ownerLabel", ""),
                principalKopecks = obj.getLong("principalKopecks"),
                annualRateBps = obj.getInt("annualRateBps"),
                startEpochDay = obj.getLong("startEpochDay"),
                endEpochDay = obj.getLong("endEpochDay"),
                payoutMode = obj.optString("payoutMode", "END_OF_TERM"),
                note = obj.optString("note", ""),
                notify7Days = obj.optBoolean("notify7Days", true),
                notify3Days = obj.optBoolean("notify3Days", true),
                notify1Day = obj.optBoolean("notify1Day", true),
                notifyOnDay = obj.optBoolean("notifyOnDay", true),
                isClosed = obj.optBoolean("isClosed", false),
                productType = obj.optString("productType", "DEPOSIT"),
                payoutDay = obj.optInt("payoutDay", 1),
                promoRateBps = obj.optNullableInt("promoRateBps"),
                promoEndEpochDay = obj.optNullableLong("promoEndEpochDay"),
                capitalizationEnabled = obj.optBoolean("capitalizationEnabled", true),
                plannedEndEpochDay = obj.optNullableLong("plannedEndEpochDay"),
                excludeFromLiquidityBuffer = obj.optBoolean("excludeFromLiquidityBuffer", false)
            )
        }

        val savingsMovements = parseArray(root.optJSONArray("savingsMovements")) { obj ->
            SavingsMovementEntity(
                id = obj.getLong("id"),
                depositId = obj.getLong("depositId"),
                amountDeltaKopecks = obj.getLong("amountDeltaKopecks"),
                epochDay = obj.getLong("epochDay"),
                note = obj.optString("note", ""),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        BackupSnapshot(
            schemaVersion = schemaVersion,
            exportedAtMillis = root.optLong("exportedAtMillis", 0L),
            appVersionName = root.optString("appVersionName", ""),
            appVersionCode = root.optInt("appVersionCode", 0),
            accounts = accounts,
            categories = categories,
            transactions = transactions,
            creditCards = creditCards,
            deposits = deposits,
            savingsMovements = savingsMovements,
            creditRemindersEnabled = creditRem,
            depositRemindersEnabled = depositRem
        )
    }

    private inline fun <T> parseArray(arr: JSONArray?, mapper: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        val result = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) {
            result.add(mapper(arr.getJSONObject(i)))
        }
        return result
    }

    private fun JSONObject.putNullableLong(key: String, value: Long?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.putNullableInt(key: String, value: Int?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key)
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return optInt(key)
    }
}
