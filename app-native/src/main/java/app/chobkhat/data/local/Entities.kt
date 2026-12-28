package app.chobkhat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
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

@Entity(tableName = "transactions", indices = [Index(value = ["accountId", "occurredAtEpochMillis"]), Index(value = ["occurredAtEpochMillis"])])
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

@Entity(tableName = "sms_account_suggestion_decisions")
data class SmsAccountSuggestionDecisionEntity(
    @PrimaryKey val accountNumber: String,
    val dismissedAt: Long = System.currentTimeMillis()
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
@Entity(tableName = "tally_operational_records", primaryKeys = ["collectionName", "recordId"], indices = [Index(value = ["collectionName", "dateValue"])])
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


/** Native asset ledger. The original Tally JSON is retained for lossless round-tripping. */
@Entity(tableName = "financial_assets")
data class FinancialAssetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val valueMinor: Long,
    val currencyCode: String,
    val icon: String = "diamond",
    val emoji: String = "",
    val color: String = "#A646C9",
    val note: String = "",
    val archived: Boolean = false,
    val payloadJson: String = "{}",
    val updatedAt: Long = System.currentTimeMillis()
)

/** One lending or borrowing agreement. Balance and status are derived from its entries. */
@Entity(tableName = "financial_loans")
data class FinancialLoanEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val person: String,
    val accountId: String,
    val currencyCode: String,
    val dateValue: String,
    val note: String = "",
    val status: String = "open",
    val payloadJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis()
)

/** Draws and repayments are separate immutable ledger entries linked to a loan. */
@Entity(tableName = "financial_loan_entries")
data class FinancialLoanEntryEntity(
    @PrimaryKey val id: String,
    val loanId: String,
    val entryKind: String,
    val amountMinor: Long,
    val accountId: String,
    val dateValue: String,
    val dueDate: String = "",
    val feeMinor: Long = 0L,
    val extraMinor: Long = 0L,
    val note: String = "",
    val payloadJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis()
)


/** A reusable person or organization involved in financial records. */
@Entity(tableName = "counterparties")
data class CounterpartyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val email: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)


/** One actual payment made against a planned installment. Partial payments are first-class ledger records. */
@Entity(tableName = "financial_commitment_payments", indices = [Index(value = ["commitmentId"]), Index(value = ["dateValue"])])
data class FinancialCommitmentPaymentEntity(
    @PrimaryKey val id: String,
    val commitmentId: String,
    val amountMinor: Long,
    val accountId: String,
    val dateValue: String,
    val note: String = "",
    val transactionId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** One real account transaction that can be allocated across several planned installments. */
@Entity(tableName = "financial_commitment_batch_payments", indices = [Index(value = ["dateValue"]), Index(value = ["accountId"])])
data class FinancialCommitmentBatchPaymentEntity(
    @PrimaryKey val id: String,
    val amountMinor: Long,
    val accountId: String,
    val dateValue: String,
    val note: String = "",
    val transactionId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** Allocation rows describe which part of one batch payment settles each installment. */
@Entity(tableName = "financial_commitment_payment_allocations", indices = [Index(value = ["paymentId"]), Index(value = ["commitmentId"])])
data class FinancialCommitmentPaymentAllocationEntity(
    @PrimaryKey val id: String,
    val paymentId: String,
    val commitmentId: String,
    val amountMinor: Long
)

/** Contract-level upfront payment made when an installment plan is created. */
@Entity(tableName = "financial_commitment_plan_advances", indices = [Index(value = ["accountId"]), Index(value = ["dateValue"])])
data class FinancialCommitmentPlanAdvanceEntity(
    @PrimaryKey val groupId: String,
    val amountMinor: Long,
    val accountId: String,
    val dateValue: String,
    val transactionId: String,
    val createdAt: Long = System.currentTimeMillis()
)

/** Planned installments and checks remain outside the account ledger until settlement is confirmed. */
@Entity(tableName = "financial_commitments", indices = [Index(value = ["dueDate"]), Index(value = ["groupId"]), Index(value = ["kind", "dueDate"])])
data class FinancialCommitmentEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val direction: String,
    val title: String,
    val person: String = "",
    val amountMinor: Long,
    val currencyCode: String,
    val dueDate: String,
    val status: String = "open",
    val checkNumber: String = "",
    val bankName: String = "",
    val groupId: String = "",
    val part: Int = 0,
    val parts: Int = 0,
    val note: String = "",
    val settlementAccountId: String = "",
    val settledAt: String = "",
    val transactionId: String = "",
    val payloadJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis()
)


/** A transaction captured quickly and completed later by the user. Drafts never affect account balances. */
@Entity(tableName = "transaction_drafts", indices = [Index(value = ["updatedAt"])])
data class TransactionDraftEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val kind: String = "expense",
    val title: String = "",
    val amountMinor: Long? = null,
    val category: String = "",
    val description: String = "",
    val accountId: String = "",
    val occurredAtEpochMillis: Long = System.currentTimeMillis(),
    val imageUrisJson: String = "[]",
    val audioPath: String = "",
    @ColumnInfo(defaultValue = "''") val targetAccountId: String = ""
)
