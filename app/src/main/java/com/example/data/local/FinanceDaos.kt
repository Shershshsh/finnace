package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE isArchived = 0 ORDER BY createdAt ASC")
    fun observeActiveAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY isArchived ASC, createdAt ASC")
    fun observeAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun getAllAccountsOnce(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE isArchived = 0")
    suspend fun getActiveAccountsOnce(): List<AccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("UPDATE accounts SET balanceKopecks = balanceKopecks + :deltaKopecks WHERE id = :accountId")
    suspend fun adjustBalance(accountId: Long, deltaKopecks: Long)

    @Query("UPDATE accounts SET balanceKopecks = :balanceKopecks WHERE id = :accountId")
    suspend fun setBalance(accountId: Long, balanceKopecks: Long)

    @Query("UPDATE accounts SET isArchived = :archived WHERE id = :accountId")
    suspend fun setArchived(accountId: Long, archived: Boolean)

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun deleteById(accountId: Long)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY isCustom ASC, id ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun getAllCategoriesOnce(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: CategoryEntity): Long

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("DELETE FROM categories WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomById(id: Long)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestampMillis DESC, id DESC")
    fun observeAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY id ASC")
    suspend fun getAllTransactionsOnce(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Update
    suspend fun update(transaction: TransactionEntity)

    @Query("UPDATE transactions SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategoryReference(categoryId: Long): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface CreditCardDao {
    @Query("SELECT * FROM credit_cards ORDER BY id ASC")
    fun observeAllCards(): Flow<List<CreditCardEntity>>

    @Query("SELECT * FROM credit_cards ORDER BY id ASC")
    suspend fun getAllCardsOnce(): List<CreditCardEntity>

    @Query("SELECT * FROM credit_cards WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CreditCardEntity?

    @Query("SELECT * FROM credit_cards WHERE accountId = :accountId LIMIT 1")
    suspend fun getByAccountId(accountId: Long): CreditCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(card: CreditCardEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(cards: List<CreditCardEntity>)

    @Update
    suspend fun update(card: CreditCardEntity)

    @Query("DELETE FROM credit_cards WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM credit_cards")
    suspend fun deleteAll()
}

@Dao
interface DepositDao {
    @Query("SELECT * FROM deposits ORDER BY isClosed ASC, endEpochDay ASC")
    fun observeAllDeposits(): Flow<List<DepositEntity>>

    @Query("SELECT * FROM deposits ORDER BY id ASC")
    suspend fun getAllDepositsOnce(): List<DepositEntity>

    @Query("SELECT * FROM deposits WHERE isClosed = 0")
    suspend fun getActiveDepositsOnce(): List<DepositEntity>

    @Query("SELECT * FROM deposits WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DepositEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(deposit: DepositEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(deposits: List<DepositEntity>)

    @Update
    suspend fun update(deposit: DepositEntity)

    @Query("DELETE FROM deposits WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM deposits")
    suspend fun deleteAll()
}

@Dao
interface SavingsMovementDao {
    @Query("SELECT * FROM savings_movements ORDER BY epochDay DESC, id DESC")
    fun observeAllMovements(): Flow<List<SavingsMovementEntity>>

    @Query("SELECT * FROM savings_movements ORDER BY id ASC")
    suspend fun getAllMovementsOnce(): List<SavingsMovementEntity>

    @Query("SELECT * FROM savings_movements WHERE depositId = :depositId ORDER BY epochDay ASC, id ASC")
    suspend fun getForDepositOnce(depositId: Long): List<SavingsMovementEntity>

    @Query("SELECT * FROM savings_movements WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavingsMovementEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(movement: SavingsMovementEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(movements: List<SavingsMovementEntity>)

    @Query("DELETE FROM savings_movements WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM savings_movements WHERE depositId = :depositId")
    suspend fun deleteForDeposit(depositId: Long)

    @Query("DELETE FROM savings_movements")
    suspend fun deleteAll()
}
