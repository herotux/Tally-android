package app.chobkhat.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseProvider {
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS sms_inbox (
                    id TEXT NOT NULL,
                    sender TEXT NOT NULL,
                    body TEXT NOT NULL,
                    receivedAt INTEGER NOT NULL,
                    reviewed INTEGER NOT NULL,
                    PRIMARY KEY(id)
                )
            """.trimIndent())
        }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE sms_inbox ADD COLUMN accountId TEXT")
            db.execSQL("ALTER TABLE sms_inbox ADD COLUMN source TEXT NOT NULL DEFAULT 'sms'")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS account_sms_senders (
                    accountId TEXT NOT NULL,
                    sender TEXT NOT NULL,
                    enabled INTEGER NOT NULL,
                    addedAt INTEGER NOT NULL,
                    PRIMARY KEY(accountId, sender)
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS tally_backup_archive (
                    id INTEGER NOT NULL PRIMARY KEY,
                    rawJson TEXT NOT NULL,
                    formatVersion INTEGER NOT NULL,
                    importedAt INTEGER NOT NULL,
                    accountCount INTEGER NOT NULL,
                    transactionCount INTEGER NOT NULL,
                    loanCount INTEGER NOT NULL,
                    assetCount INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS tally_backup_records (
                    collectionName TEXT NOT NULL,
                    recordId TEXT NOT NULL,
                    payloadJson TEXT NOT NULL,
                    PRIMARY KEY(collectionName, recordId)
                )
            """.trimIndent())
        }
    }

    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN payloadJson TEXT NOT NULL DEFAULT '{}' ")
            db.execSQL("ALTER TABLE transactions ADD COLUMN payloadJson TEXT NOT NULL DEFAULT '{}' ")
        }
    }

    private val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS tally_operational_records (
                    collectionName TEXT NOT NULL,
                    recordId TEXT NOT NULL,
                    title TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    status TEXT NOT NULL,
                    amount INTEGER,
                    dateValue TEXT NOT NULL,
                    accountId TEXT NOT NULL,
                    person TEXT NOT NULL,
                    groupId TEXT NOT NULL,
                    part INTEGER,
                    parts INTEGER,
                    direction TEXT NOT NULL,
                    currency TEXT NOT NULL,
                    payloadJson TEXT NOT NULL,
                    PRIMARY KEY(collectionName, recordId)
                )
            """.trimIndent())
        }
    }

    private val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_assets (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, valueMinor INTEGER NOT NULL,
                    currencyCode TEXT NOT NULL, icon TEXT NOT NULL, emoji TEXT NOT NULL, color TEXT NOT NULL,
                    note TEXT NOT NULL, archived INTEGER NOT NULL, payloadJson TEXT NOT NULL, updatedAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_loans (
                    id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, person TEXT NOT NULL, accountId TEXT NOT NULL,
                    currencyCode TEXT NOT NULL, dateValue TEXT NOT NULL, note TEXT NOT NULL, status TEXT NOT NULL,
                    payloadJson TEXT NOT NULL, createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_loan_entries (
                    id TEXT NOT NULL PRIMARY KEY, loanId TEXT NOT NULL, entryKind TEXT NOT NULL,
                    amountMinor INTEGER NOT NULL, accountId TEXT NOT NULL, dateValue TEXT NOT NULL,
                    dueDate TEXT NOT NULL, feeMinor INTEGER NOT NULL, extraMinor INTEGER NOT NULL,
                    note TEXT NOT NULL, payloadJson TEXT NOT NULL, createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_loan_entries_loanId ON financial_loan_entries(loanId)")
        }
    }

    private val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS counterparties (
                    id TEXT NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    phone TEXT NOT NULL,
                    email TEXT NOT NULL,
                    note TEXT NOT NULL,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL
                )
            """.trimIndent())
        }
    }


    private val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_commitments (
                    id TEXT NOT NULL PRIMARY KEY,
                    kind TEXT NOT NULL,
                    direction TEXT NOT NULL,
                    title TEXT NOT NULL,
                    person TEXT NOT NULL,
                    amountMinor INTEGER NOT NULL,
                    currencyCode TEXT NOT NULL,
                    dueDate TEXT NOT NULL,
                    status TEXT NOT NULL,
                    checkNumber TEXT NOT NULL,
                    bankName TEXT NOT NULL,
                    groupId TEXT NOT NULL,
                    part INTEGER NOT NULL,
                    parts INTEGER NOT NULL,
                    note TEXT NOT NULL,
                    settlementAccountId TEXT NOT NULL,
                    settledAt TEXT NOT NULL,
                    transactionId TEXT NOT NULL,
                    payloadJson TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitments_dueDate ON financial_commitments(dueDate)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitments_groupId ON financial_commitments(groupId)")
        }
    }

    private val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_accountId_occurredAtEpochMillis ON transactions(accountId, occurredAtEpochMillis)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_occurredAtEpochMillis ON transactions(occurredAtEpochMillis)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_tally_operational_records_collectionName_dateValue ON tally_operational_records(collectionName, dateValue)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitments_kind_dueDate ON financial_commitments(kind, dueDate)")
        }
    }

    private val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_commitment_payments (
                    id TEXT NOT NULL PRIMARY KEY,
                    commitmentId TEXT NOT NULL,
                    amountMinor INTEGER NOT NULL,
                    accountId TEXT NOT NULL,
                    dateValue TEXT NOT NULL,
                    note TEXT NOT NULL,
                    transactionId TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_payments_commitmentId ON financial_commitment_payments(commitmentId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_payments_dateValue ON financial_commitment_payments(dateValue)")
            db.execSQL("""
                INSERT INTO financial_commitment_payments
                    (id, commitmentId, amountMinor, accountId, dateValue, note, transactionId, createdAt)
                SELECT 'legacy-' || id, id, amountMinor, settlementAccountId, settledAt, '', transactionId, createdAt
                FROM financial_commitments
                WHERE status = 'done' AND transactionId <> '' AND settlementAccountId <> '' AND settledAt <> ''
            """.trimIndent())
        }
    }

    private val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_commitment_batch_payments (
                    id TEXT NOT NULL PRIMARY KEY,
                    amountMinor INTEGER NOT NULL,
                    accountId TEXT NOT NULL,
                    dateValue TEXT NOT NULL,
                    note TEXT NOT NULL,
                    transactionId TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_batch_payments_dateValue ON financial_commitment_batch_payments(dateValue)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_batch_payments_accountId ON financial_commitment_batch_payments(accountId)")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_commitment_payment_allocations (
                    id TEXT NOT NULL PRIMARY KEY,
                    paymentId TEXT NOT NULL,
                    commitmentId TEXT NOT NULL,
                    amountMinor INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_payment_allocations_paymentId ON financial_commitment_payment_allocations(paymentId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_payment_allocations_commitmentId ON financial_commitment_payment_allocations(commitmentId)")
        }
    }

    private val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS financial_commitment_plan_advances (
                    groupId TEXT NOT NULL PRIMARY KEY,
                    amountMinor INTEGER NOT NULL,
                    accountId TEXT NOT NULL,
                    dateValue TEXT NOT NULL,
                    transactionId TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_plan_advances_accountId ON financial_commitment_plan_advances(accountId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_commitment_plan_advances_dateValue ON financial_commitment_plan_advances(dateValue)")
        }
    }

    private val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS transaction_drafts (
                    id TEXT NOT NULL PRIMARY KEY,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    kind TEXT NOT NULL,
                    title TEXT NOT NULL,
                    amountMinor INTEGER,
                    category TEXT NOT NULL,
                    description TEXT NOT NULL,
                    accountId TEXT NOT NULL,
                    occurredAtEpochMillis INTEGER NOT NULL,
                    imageUrisJson TEXT NOT NULL,
                    audioPath TEXT NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_transaction_drafts_updatedAt ON transaction_drafts(updatedAt)")
        }
    }

    private val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE transaction_drafts ADD COLUMN targetAccountId TEXT NOT NULL DEFAULT ''")
        }
    }

    private val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS sms_account_suggestion_decisions (
                    accountNumber TEXT NOT NULL PRIMARY KEY,
                    dismissedAt INTEGER NOT NULL
                )
            """.trimIndent())
        }
    }

    @Volatile
    private var instance: ChobKhatDatabase? = null

    fun closeForRestore() = synchronized(this) {
        instance?.close()
        instance = null
    }

    fun get(context: Context): ChobKhatDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ChobKhatDatabase::class.java,
                "chobkhat.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15).build().also { instance = it }
        }
}
