package app.chobkhat.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val balanceMinor: Long,
    val currencyCode: String = "IRR",
    val archived: Boolean = false
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val title: String,
    val amountMinor: Long,
    val occurredAtEpochMillis: Long,
    val kind: String
)

@Entity(tableName = "sms_inbox")
data class SmsInboxEntity(
    @PrimaryKey val id: String,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val reviewed: Boolean = false
)
