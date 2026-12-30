package app.chobkhat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class AccountTransactionCount(val accountId: String, val count: Int)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :accountId LIMIT 1")
    suspend fun get(accountId: String): AccountEntity?

    @Query("SELECT * FROM accounts")
    suspend fun getAllNow(): List<AccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun delete(accountId: String)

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

    @Query("SELECT * FROM transactions WHERE id = :transactionId LIMIT 1")
    suspend fun get(transactionId: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE payloadJson LIKE '%\"shoppingItemId\":\"' || :itemId || '\"%' LIMIT 1")
    suspend fun findShoppingPurchase(itemId: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE accountId = :accountId ORDER BY occurredAtEpochMillis DESC")
    fun observeForAccount(accountId: String): Flow<List<TransactionEntity>>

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

    @Query("DELETE FROM transactions WHERE id = :transactionId")
    suspend fun delete(transactionId: String): Int

    @Query("""
        UPDATE transactions
        SET accountId = CASE WHEN accountId = :sourceAccountId THEN :targetAccountId ELSE accountId END,
            payloadJson = replace(
                replace(payloadJson, '"account":"' || :sourceAccountId || '"', '"account":"' || :targetAccountId || '"'),
                '"to":"' || :sourceAccountId || '"', '"to":"' || :targetAccountId || '"'
            )
        WHERE accountId = :sourceAccountId OR payloadJson LIKE '%' || '"to":"' || :sourceAccountId || '"' || '%'
    """)
    suspend fun moveAccountTransactions(sourceAccountId: String, targetAccountId: String): Int

    @Query("SELECT COUNT(*) > 0 FROM transactions WHERE accountId = :accountId OR payloadJson LIKE '%' || :accountId || '%'")
    fun observeHasTransactionsForAccount(accountId: String): Flow<Boolean>

    @Query("SELECT accountId, COUNT(*) AS count FROM transactions GROUP BY accountId")
    fun observeAccountTransactionCounts(): Flow<List<AccountTransactionCount>>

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

    @Query("UPDATE sms_inbox SET accountId = :accountId WHERE id = :id")
    suspend fun assignAccount(id: String, accountId: String)

    @Query("UPDATE sms_inbox SET accountId = :targetAccountId WHERE accountId = :sourceAccountId")
    suspend fun moveAccountMessages(sourceAccountId: String, targetAccountId: String): Int

    @Query("DELETE FROM sms_inbox")
    suspend fun deleteAll()
}

@Dao
interface SmsAccountSuggestionDecisionDao {
    @Query("SELECT EXISTS(SELECT 1 FROM sms_account_suggestion_decisions WHERE accountNumber = :accountNumber)")
    suspend fun isDismissed(accountNumber: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun dismiss(item: SmsAccountSuggestionDecisionEntity)
}

@Dao
interface AccountSmsSenderDao {
    @Query("SELECT * FROM account_sms_senders WHERE accountId = :accountId ORDER BY addedAt")
    fun observeForAccount(accountId: String): Flow<List<AccountSmsSenderEntity>>

    @Query("SELECT * FROM account_sms_senders WHERE enabled = 1")
    suspend fun findEnabledSenders(): List<AccountSmsSenderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(item: AccountSmsSenderEntity)

    @Query("DELETE FROM account_sms_senders WHERE accountId = :accountId AND sender = :sender")
    suspend fun remove(accountId: String, sender: String)

    @Query("UPDATE account_sms_senders SET enabled = :enabled WHERE accountId = :accountId")
    suspend fun setEnabled(accountId: String, enabled: Boolean)

    @Query("DELETE FROM account_sms_senders WHERE accountId = :accountId")
    suspend fun deleteForAccount(accountId: String)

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

    @Query("SELECT * FROM tally_operational_records WHERE collectionName = :collectionName ORDER BY dateValue DESC, recordId")
    fun observeOperationalRecords(collectionName: String): Flow<List<TallyOperationalRecordEntity>>

    @Query("""
        UPDATE tally_operational_records
        SET accountId = :targetAccountId,
            payloadJson = replace(payloadJson, '"account":"' || :sourceAccountId || '"', '"account":"' || :targetAccountId || '"')
        WHERE accountId = :sourceAccountId
    """)
    suspend fun moveOperationalAccountReferences(sourceAccountId: String, targetAccountId: String): Int

    @Query("""
        UPDATE tally_backup_records
        SET payloadJson = replace(
            replace(payloadJson, '"account":"' || :sourceAccountId || '"', '"account":"' || :targetAccountId || '"'),
            '"to":"' || :sourceAccountId || '"', '"to":"' || :targetAccountId || '"'
        )
        WHERE payloadJson LIKE '%' || '"account":"' || :sourceAccountId || '"' || '%'
           OR payloadJson LIKE '%' || '"to":"' || :sourceAccountId || '"' || '%'
    """)
    suspend fun moveRawBackupAccountReferences(sourceAccountId: String, targetAccountId: String): Int

    @Query("""
        UPDATE tally_backup_archive
        SET rawJson = replace(
            replace(rawJson, '"account":"' || :sourceAccountId || '"', '"account":"' || :targetAccountId || '"'),
            '"to":"' || :sourceAccountId || '"', '"to":"' || :targetAccountId || '"'
        )
        WHERE id = 1
    """)
    suspend fun moveArchiveAccountReferences(sourceAccountId: String, targetAccountId: String): Int

    @Query("SELECT * FROM tally_operational_records ORDER BY collectionName, dateValue DESC")
    fun observeAllOperationalRecords(): Flow<List<TallyOperationalRecordEntity>>

    @Query("SELECT * FROM tally_backup_records ORDER BY collectionName, recordId")
    fun observeAllBackupRecords(): Flow<List<TallyBackupRecordEntity>>

    @Query("SELECT COUNT(*) FROM tally_operational_records WHERE collectionName = :collectionName")
    suspend fun countOperationalRecords(collectionName: String): Int
}


@Dao
interface FinancialAssetDao {
    @Query("SELECT * FROM financial_assets WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<FinancialAssetEntity>>

    @Query("SELECT * FROM financial_assets WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FinancialAssetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialAssetEntity)

    @Query("DELETE FROM financial_assets")
    suspend fun deleteAll()

    @Query("DELETE FROM financial_assets WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE financial_assets SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)
}

@Dao
interface FinancialLoanDao {
    @Query("SELECT * FROM financial_loans ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FinancialLoanEntity>>

    @Query("SELECT * FROM financial_loans WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FinancialLoanEntity?

    @Query("""
        SELECT * FROM financial_loans
        WHERE kind = :kind AND currencyCode = :currencyCode
          AND status = 'open' AND lower(trim(person)) = lower(trim(:person))
        ORDER BY createdAt DESC LIMIT 1
    """)
    suspend fun findOpenMatching(kind: String, person: String, currencyCode: String): FinancialLoanEntity?

    @Query("""
        SELECT * FROM financial_loans
        WHERE kind = :kind AND currencyCode = :currencyCode AND status = 'open'
          AND payloadJson LIKE '%' || '"counterpartyId":"' || :counterpartyId || '"' || '%'
        ORDER BY createdAt DESC LIMIT 1
    """)
    suspend fun findOpenMatchingCounterparty(kind: String, counterpartyId: String, currencyCode: String): FinancialLoanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialLoanEntity)

    @Query("DELETE FROM financial_loans")
    suspend fun deleteAll()

    @Query("""
        UPDATE financial_loans
        SET accountId = :targetAccountId,
            payloadJson = replace(payloadJson, '"account":"' || :sourceAccountId || '"', '"account":"' || :targetAccountId || '"')
        WHERE accountId = :sourceAccountId
    """)
    suspend fun moveAccountLoans(sourceAccountId: String, targetAccountId: String): Int

    @Query("DELETE FROM financial_loans WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE financial_loans SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: String)
}

@Dao
interface FinancialLoanEntryDao {
    @Query("SELECT * FROM financial_loan_entries ORDER BY dateValue, createdAt")
    fun observeAll(): Flow<List<FinancialLoanEntryEntity>>

    @Query("SELECT * FROM financial_loan_entries WHERE loanId = :loanId ORDER BY dateValue, createdAt")
    fun observeForLoan(loanId: String): Flow<List<FinancialLoanEntryEntity>>

    @Query("SELECT * FROM financial_loan_entries WHERE loanId = :loanId ORDER BY dateValue, createdAt")
    suspend fun getForLoan(loanId: String): List<FinancialLoanEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialLoanEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<FinancialLoanEntryEntity>)

    @Query("DELETE FROM financial_loan_entries")
    suspend fun deleteAll()

    @Query("DELETE FROM financial_loan_entries WHERE id = :id")
    suspend fun delete(id: String)

    @Query("""
        UPDATE financial_loan_entries
        SET accountId = :targetAccountId,
            payloadJson = replace(payloadJson, '"account":"' || :sourceAccountId || '"', '"account":"' || :targetAccountId || '"')
        WHERE accountId = :sourceAccountId
    """)
    suspend fun moveAccountEntries(sourceAccountId: String, targetAccountId: String): Int

    @Query("DELETE FROM financial_loan_entries WHERE loanId = :loanId")
    suspend fun deleteForLoan(loanId: String)
}


@Dao
interface CounterpartyDao {
    @Query("SELECT * FROM counterparties ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<CounterpartyEntity>>

    @Query("SELECT * FROM counterparties WHERE id = :id LIMIT 1")
    suspend fun get(id: String): CounterpartyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CounterpartyEntity)

    @Query("DELETE FROM counterparties WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM counterparties")
    suspend fun deleteAll()
}


@Dao
interface FinancialCommitmentPaymentDao {
    @Query("SELECT * FROM financial_commitment_payments ORDER BY dateValue, createdAt")
    fun observeAll(): Flow<List<FinancialCommitmentPaymentEntity>>

    @Query("SELECT * FROM financial_commitment_payments WHERE commitmentId = :commitmentId ORDER BY dateValue, createdAt")
    fun observeForCommitment(commitmentId: String): Flow<List<FinancialCommitmentPaymentEntity>>

    @Query("SELECT * FROM financial_commitment_payments")
    suspend fun getAll(): List<FinancialCommitmentPaymentEntity>

    @Query("SELECT * FROM financial_commitment_payments WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FinancialCommitmentPaymentEntity?

    @Query("SELECT * FROM financial_commitment_payments WHERE commitmentId = :commitmentId ORDER BY dateValue, createdAt")
    suspend fun getForCommitment(commitmentId: String): List<FinancialCommitmentPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialCommitmentPaymentEntity)

    @Query("DELETE FROM financial_commitment_payments WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM financial_commitment_payments WHERE commitmentId = :commitmentId")
    suspend fun deleteForCommitment(commitmentId: String)

    @Query("DELETE FROM financial_commitment_payments")
    suspend fun deleteAll()
}

@Dao
interface FinancialCommitmentBatchPaymentDao {
    @Query("SELECT * FROM financial_commitment_batch_payments ORDER BY dateValue DESC, createdAt DESC")
    fun observeAll(): Flow<List<FinancialCommitmentBatchPaymentEntity>>

    @Query("SELECT * FROM financial_commitment_batch_payments")
    suspend fun getAll(): List<FinancialCommitmentBatchPaymentEntity>

    @Query("SELECT * FROM financial_commitment_batch_payments WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FinancialCommitmentBatchPaymentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialCommitmentBatchPaymentEntity)

    @Query("DELETE FROM financial_commitment_batch_payments WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM financial_commitment_batch_payments")
    suspend fun deleteAll()
}

@Dao
interface FinancialCommitmentPaymentAllocationDao {
    @Query("SELECT * FROM financial_commitment_payment_allocations")
    fun observeAll(): Flow<List<FinancialCommitmentPaymentAllocationEntity>>

    @Query("SELECT * FROM financial_commitment_payment_allocations")
    suspend fun getAll(): List<FinancialCommitmentPaymentAllocationEntity>

    @Query("SELECT * FROM financial_commitment_payment_allocations WHERE paymentId = :paymentId")
    suspend fun getForPayment(paymentId: String): List<FinancialCommitmentPaymentAllocationEntity>

    @Query("SELECT * FROM financial_commitment_payment_allocations WHERE commitmentId = :commitmentId")
    suspend fun getForCommitment(commitmentId: String): List<FinancialCommitmentPaymentAllocationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FinancialCommitmentPaymentAllocationEntity>)

    @Query("DELETE FROM financial_commitment_payment_allocations WHERE paymentId = :paymentId")
    suspend fun deleteForPayment(paymentId: String)

    @Query("DELETE FROM financial_commitment_payment_allocations")
    suspend fun deleteAll()
}

@Dao
interface FinancialCommitmentPlanAdvanceDao {
    @Query("SELECT * FROM financial_commitment_plan_advances")
    fun observeAll(): Flow<List<FinancialCommitmentPlanAdvanceEntity>>

    @Query("SELECT * FROM financial_commitment_plan_advances")
    suspend fun getAll(): List<FinancialCommitmentPlanAdvanceEntity>

    @Query("SELECT * FROM financial_commitment_plan_advances WHERE groupId = :groupId LIMIT 1")
    suspend fun get(groupId: String): FinancialCommitmentPlanAdvanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialCommitmentPlanAdvanceEntity)

    @Query("DELETE FROM financial_commitment_plan_advances WHERE groupId = :groupId")
    suspend fun delete(groupId: String)

    @Query("DELETE FROM financial_commitment_plan_advances")
    suspend fun deleteAll()
}

@Dao
interface FinancialCommitmentDao {
    @Query("SELECT * FROM financial_commitments WHERE kind = :kind ORDER BY dueDate, createdAt")
    fun observeByKind(kind: String): Flow<List<FinancialCommitmentEntity>>

    @Query("SELECT * FROM financial_commitments ORDER BY dueDate, createdAt")
    fun observeAll(): Flow<List<FinancialCommitmentEntity>>

    @Query("SELECT * FROM financial_commitments WHERE kind = 'installment' ORDER BY dueDate, createdAt")
    suspend fun getAllInstallments(): List<FinancialCommitmentEntity>

    @Query("SELECT * FROM financial_commitments WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FinancialCommitmentEntity?

    @Query("SELECT * FROM financial_commitments WHERE kind = :kind AND status = :status ORDER BY dueDate")
    suspend fun getByKindAndStatus(kind: String, status: String): List<FinancialCommitmentEntity>

    @Query("SELECT * FROM financial_commitments WHERE groupId = :groupId ORDER BY part")
    suspend fun getByGroupId(groupId: String): List<FinancialCommitmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FinancialCommitmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FinancialCommitmentEntity>)

    @Query("DELETE FROM financial_commitments")
    suspend fun deleteAll()

    @Query("DELETE FROM financial_commitments WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE financial_commitments SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: String)
}


@Dao
interface TransactionDraftDao {
    @Query("SELECT * FROM transaction_drafts ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TransactionDraftEntity>>

    @Query("SELECT * FROM transaction_drafts WHERE id = :id LIMIT 1")
    suspend fun get(id: String): TransactionDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TransactionDraftEntity)

    @Query("DELETE FROM transaction_drafts WHERE id = :id")
    suspend fun delete(id: String): Int
}
