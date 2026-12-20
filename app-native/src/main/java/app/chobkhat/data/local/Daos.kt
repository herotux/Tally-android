package app.chobkhat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<AccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Query("UPDATE accounts SET balanceMinor = balanceMinor + :delta WHERE id = :accountId")
    suspend fun adjustBalance(accountId: String, delta: Long)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY occurredAtEpochMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<TransactionEntity>>

    @Query("""
        SELECT transactions.* FROM transactions
        INNER JOIN accounts ON accounts.id = transactions.accountId
        WHERE accounts.currencyCode = :currencyCode
          AND transactions.occurredAtEpochMillis >= :start
          AND transactions.occurredAtEpochMillis < :end
        ORDER BY transactions.occurredAtEpochMillis DESC
    """)
    fun observeBetweenForCurrency(
        currencyCode: String,
        start: Long,
        end: Long
    ): Flow<List<TransactionEntity>>

    @Query("""
        SELECT transactions.* FROM transactions
        INNER JOIN accounts ON accounts.id = transactions.accountId
        WHERE accounts.currencyCode = :currencyCode
        ORDER BY transactions.occurredAtEpochMillis DESC
        LIMIT :limit
    """)
    fun observeRecentForCurrency(
        currencyCode: String,
        limit: Int = 8
    ): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: TransactionEntity)
}

@Dao
interface SmsInboxDao {
    @Query("SELECT * FROM sms_inbox WHERE reviewed = 0 ORDER BY receivedAt DESC")
    fun observeUnreviewed(): Flow<List<SmsInboxEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: SmsInboxEntity)

    @Query("UPDATE sms_inbox SET reviewed = 1 WHERE id = :id")
    suspend fun markReviewed(id: String)
}
