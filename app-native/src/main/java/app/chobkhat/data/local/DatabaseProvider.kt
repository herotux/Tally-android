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

    @Volatile
    private var instance: ChobKhatDatabase? = null

    fun get(context: Context): ChobKhatDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ChobKhatDatabase::class.java,
                "chobkhat.db"
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
}
