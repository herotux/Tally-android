package app.chobkhat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class,
        TransactionEntity::class,
        SmsInboxEntity::class,
        AccountSmsSenderEntity::class,
        TallyBackupArchiveEntity::class,
        TallyBackupRecordEntity::class,
        TallyOperationalRecordEntity::class,
        FinancialAssetEntity::class,
        FinancialLoanEntity::class,
        FinancialLoanEntryEntity::class,
        CounterpartyEntity::class,
        FinancialCommitmentEntity::class,
        FinancialCommitmentPaymentEntity::class
    ],
    version = 10,
    exportSchema = true
)
abstract class ChobKhatDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun transactions(): TransactionDao
    abstract fun smsInbox(): SmsInboxDao
    abstract fun accountSmsSenders(): AccountSmsSenderDao
    abstract fun tallyBackup(): TallyBackupDao
    abstract fun financialAssets(): FinancialAssetDao
    abstract fun financialLoans(): FinancialLoanDao
    abstract fun financialLoanEntries(): FinancialLoanEntryDao
    abstract fun counterparties(): CounterpartyDao
    abstract fun financialCommitments(): FinancialCommitmentDao
    abstract fun financialCommitmentPayments(): FinancialCommitmentPaymentDao
}
