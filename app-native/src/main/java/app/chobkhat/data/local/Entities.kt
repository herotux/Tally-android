package app.chobkhat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val balanceMinor: Long,
    val currencyCode: String = "IRR",
    val archived: Boolean = false,
    @ColumnInfo(defaultValue = "'{}'") val payloadJson: String = "{}"
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val title: String,
    val amountMinor: Long,
    val occurredAtEpochMillis: Long,
    val kind: String,
    @ColumnInfo(defaultValue = "'{}'") val payloadJson: String = "{}"
)

@Entity(tableName = "sms_inbox")
data class SmsInboxEntity(
    @PrimaryKey val id: String,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val reviewed: Boolean = false,
    val accountId: String? = null,
    @ColumnInfo(defaultValue = "'sms'") val source: String = "sms"
)

@Entity(tableName = "account_sms_senders", primaryKeys = ["accountId", "sender"])
data class AccountSmsSenderEntity(
    val accountId: String,
    val sender: String,
    val enabled: Boolean = true,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tally_backup_archive")
data class TallyBackupArchiveEntity(
    @PrimaryKey val id: Int = 1,
    val rawJson: String,
    val formatVersion: Int,
    val importedAt: Long,
    val accountCount: Int,
    val transactionCount: Int,
    val loanCount: Int,
    val assetCount: Int
)

/* Full-fidelity copy of every Tally collection row. Unknown and not-yet-native fields remain recoverable. */
@Entity(tableName = "tally_backup_records", primaryKeys = ["collectionName", "recordId"])
data class TallyBackupRecordEntity(
    val collectionName: String,
    val recordId: String,
    val payloadJson: String
)

/**
 * Indexed, typed projection of Tally collections that do not yet have dedicated native screens.
 * The complete source row is retained so no legacy field is discarded.
 */
@Entity(tableName = "tally_operational_records", primaryKeys = ["collectionName", "recordId"])
data class TallyOperationalRecordEntity(
    val collectionName: String,
    val recordId: String,
    val title: String,
    val kind: String,
    val status: String,
    val amount: Long?,
    val dateValue: String,
    val accountId: String,
    val person: String,
    val groupId: String,
    val part: Int?,
    val parts: Int?,
    val direction: String,
    val currency: String,
    val payloadJson: String
)
