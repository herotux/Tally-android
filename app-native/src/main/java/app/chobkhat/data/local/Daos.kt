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

    @Query("SELECT * FROM accounts ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<AccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()

    @Query("UPDATE accounts SET balanceMinor = balanceMinor + :delta WHERE id = :accountId")
    suspend fun adjustBalance(accountId: String, delta: Long)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY occurredAtEpochMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY occurredAtEpochMillis DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("""
        SELECT transactions.* FROM transactions
        INNER JOIN accounts ON accounts.id = transactions.accountId
        WHERE accounts.currencyCode = :currencyCode
          AND transactions.occurredAtEpochMillis >= :start
          AND transactions.occurredAtEpochMillis < :end
        ORDER BY transactions.occurredAtEpochMillis DESC
    """)
    fun observeBetweenForCurrency(currencyCode: String, start: Long, end: Long): Flow<List<TransactionEntity>>

    @Query("""
        SELECT transactions.* FROM transactions
        INNER JOIN accounts ON accounts.id = transactions.accountId
        WHERE accounts.currencyCode = :currencyCode
        ORDER BY transactions.occurredAtEpochMillis DESC
        LIMIT :limit
    """)
    fun observeRecentForCurrency(currencyCode: String, limit: Int = 8): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface SmsInboxDao {
    @Query("SELECT * FROM sms_inbox WHERE reviewed = 0 ORDER BY receivedAt DESC")
    fun observeUnreviewed(): Flow<List<SmsInboxEntity>>

    @Query("SELECT * FROM sms_inbox ORDER BY receivedAt DESC")
    fun observeAll(): Flow<List<SmsInboxEntity>>

    @Query("SELECT * FROM sms_inbox WHERE reviewed = 0 AND accountId = :accountId ORDER BY receivedAt DESC")
    fun observeUnreviewedForAccount(accountId: String): Flow<List<SmsInboxEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: SmsInboxEntity)

    @Query("UPDATE sms_inbox SET reviewed = 1 WHERE id = :id")
    suspend fun markReviewed(id: String)

    @Query("DELETE FROM sms_inbox")
    suspend fun deleteAll()
}

@Dao
interface AccountSmsSenderDao {
    @Query("SELECT * FROM account_sms_senders WHERE accountId = :accountId ORDER BY addedAt")
    fun observeForAccount(accountId: String): Flow<List<AccountSmsSenderEntity>>

    @Query("SELECT * FROM account_sms_senders WHERE sender = :sender AND enabled = 1")
    suspend fun findAccountsForSender(sender: String): List<AccountSmsSenderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(item: AccountSmsSenderEntity)

    @Query("DELETE FROM account_sms_senders WHERE accountId = :accountId AND sender = :sender")
    suspend fun remove(accountId: String, sender: String)

    @Query("UPDATE account_sms_senders SET enabled = :enabled WHERE accountId = :accountId")
    suspend fun setEnabled(accountId: String, enabled: Boolean)

    @Query("DELETE FROM account_sms_senders")
    suspend fun deleteAll()
}

@Dao
interface TallyBackupDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveArchive(archive: TallyBackupArchiveEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRecords(records: List<TallyBackupRecordEntity>)

    @Query("DELETE FROM tally_backup_records")
    suspend fun clearRecords()

    @Query("SELECT * FROM tally_backup_archive WHERE id = 1")
    suspend fun getArchive(): TallyBackupArchiveEntity?

    @Query("SELECT COUNT(*) FROM tally_backup_records")
    suspend fun countRecords(): Int

    @Query("SELECT * FROM tally_backup_records WHERE collectionName = :collectionName ORDER BY recordId")
    suspend fun getRecords(collectionName: String): List<TallyBackupRecordEntity>

    @Query("SELECT * FROM tally_backup_records ORDER BY collectionName, recordId")
    suspend fun getAllRecords(): List<TallyBackupRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOperationalRecords(records: List<TallyOperationalRecordEntity>)

    @Query("DELETE FROM tally_operational_records")
    suspend fun clearOperationalRecords()

    @Query("SELECT * FROM tally_operational_records WHERE collectionName = :collectionName ORDER BY dateValue, recordId")
    suspend fun getOperationalRecords(collectionName: String): List<TallyOperationalRecordEntity>

    @Query("SELECT * FROM tally_operational_records ORDER BY collectionName, dateValue DESC")
    fun observeAllOperationalRecords(): Flow<List<TallyOperationalRecordEntity>>

    @Query("SELECT * FROM tally_backup_records ORDER BY collectionName, recordId")
    fun observeAllBackupRecords(): Flow<List<TallyBackupRecordEntity>>

    @Query("SELECT COUNT(*) FROM tally_operational_records WHERE collectionName = :collectionName")
    suspend fun countOperationalRecords(collectionName: String): Int
}
