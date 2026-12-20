package app.chobkhat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [AccountEntity::class, TransactionEntity::class, SmsInboxEntity::class],
    version = 2,
    exportSchema = true
)
abstract class ChobKhatDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun transactions(): TransactionDao
    abstract fun smsInbox(): SmsInboxDao
}
