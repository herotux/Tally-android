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

    @Volatile
    private var instance: ChobKhatDatabase? = null

    fun get(context: Context): ChobKhatDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ChobKhatDatabase::class.java,
                "chobkhat.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
        }
}
