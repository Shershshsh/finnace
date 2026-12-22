package com.example.domain

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType

data class UsageRankedCollections(
    val allAccountsByUsage: List<AccountEntity> = emptyList(),
    val debitAccountsByUsage: List<AccountEntity> = emptyList(),
    val creditAccountsByUsage: List<AccountEntity> = emptyList(),
    val expenseCategoriesByUsage: List<CategoryEntity> = emptyList(),
    val incomeCategoriesByUsage: List<CategoryEntity> = emptyList(),
    val accountUsageCounts: Map<Long, Int> = emptyMap(),
    val categoryUsageCounts: Map<Long, Int> = emptyMap()
)

object UsageRanker {

    private const val RECENT_WINDOW_DAYS = 90

    fun rank(
        activeAccounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        transactions: List<TransactionEntity>,
        today: CalendarDate = CalendarDate.today()
    ): UsageRankedCollections {
        val recentCutoffMillis = today.plusDays(-RECENT_WINDOW_DAYS).toStartOfDayLocalMillis()

        val accountScores = HashMap<Long, Int>()
        val accountCounts = HashMap<Long, Int>()
        val accountLastUsed = HashMap<Long, Long>()

        val categoryScores = HashMap<Long, Int>()
        val categoryCounts = HashMap<Long, Int>()
        val categoryLastUsed = HashMap<Long, Long>()

        for (tx in transactions) {
            val isRecent = tx.timestampMillis >= recentCutoffMillis
            val weight = if (isRecent) 2 else 1

            accountScores[tx.accountId] = (accountScores[tx.accountId] ?: 0) + weight
            accountCounts[tx.accountId] = (accountCounts[tx.accountId] ?: 0) + 1
            val prevAccTs = accountLastUsed[tx.accountId] ?: 0L
            if (tx.timestampMillis > prevAccTs) {
                accountLastUsed[tx.accountId] = tx.timestampMillis
            }

            tx.targetAccountId?.let { targetId ->
                accountScores[targetId] = (accountScores[targetId] ?: 0) + 1
                accountCounts[targetId] = (accountCounts[targetId] ?: 0) + 1
                val prevTargetTs = accountLastUsed[targetId] ?: 0L
                if (tx.timestampMillis > prevTargetTs) {
                    accountLastUsed[targetId] = tx.timestampMillis
                }
            }

            tx.categoryId?.let { catId ->
                categoryScores[catId] = (categoryScores[catId] ?: 0) + weight
                categoryCounts[catId] = (categoryCounts[catId] ?: 0) + 1
                val prevCatTs = categoryLastUsed[catId] ?: 0L
                if (tx.timestampMillis > prevCatTs) {
                    categoryLastUsed[catId] = tx.timestampMillis
                }
            }
        }

        val accountIndex = activeAccounts.withIndex().associate { it.value.id to it.index }
        val sortedAccounts = activeAccounts.sortedWith(
            compareByDescending<AccountEntity> { accountScores[it.id] ?: 0 }
                .thenByDescending { accountLastUsed[it.id] ?: 0L }
                .thenBy { accountIndex[it.id] ?: Int.MAX_VALUE }
        )

        val categoryIndex = categories.withIndex().associate { it.value.id to it.index }
        val sortedExpenseCategories = categories
            .filter { it.type == TransactionType.EXPENSE }
            .sortedWith(
                compareByDescending<CategoryEntity> { categoryScores[it.id] ?: 0 }
                    .thenByDescending { categoryLastUsed[it.id] ?: 0L }
                    .thenBy { categoryIndex[it.id] ?: Int.MAX_VALUE }
                    .thenBy { it.id }
            )

        val sortedIncomeCategories = categories
            .filter { it.type == TransactionType.INCOME }
            .sortedWith(
                compareByDescending<CategoryEntity> { categoryScores[it.id] ?: 0 }
                    .thenByDescending { categoryLastUsed[it.id] ?: 0L }
                    .thenBy { categoryIndex[it.id] ?: Int.MAX_VALUE }
                    .thenBy { it.id }
            )

        return UsageRankedCollections(
            allAccountsByUsage = sortedAccounts,
            debitAccountsByUsage = sortedAccounts.filter { it.type != AccountType.CREDIT },
            creditAccountsByUsage = sortedAccounts.filter { it.type == AccountType.CREDIT },
            expenseCategoriesByUsage = sortedExpenseCategories,
            incomeCategoriesByUsage = sortedIncomeCategories,
            accountUsageCounts = accountCounts,
            categoryUsageCounts = categoryCounts
        )
    }
}
