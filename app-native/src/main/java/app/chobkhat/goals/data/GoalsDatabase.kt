package app.chobkhat.goals.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "goals", indices = [Index("parentId"), Index("status")])
data class GoalEntity(
    @PrimaryKey val id: String,
    val parentId: String?,
    val title: String,
    val description: String,
    val status: String,
    val weight: Double,
    val startAtEpochDay: Long?,
    val dueAtEpochDay: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "goal_key_results",
    foreignKeys = [ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("goalId")]
)
data class GoalKeyResultEntity(
    @PrimaryKey val id: String,
    val goalId: String,
    val title: String,
    val kind: String,
    val startValue: Double,
    val targetValue: Double,
    val currentValue: Double,
    val weight: Double,
    val completed: Boolean
)

@Entity(
    tableName = "goal_actions",
    foreignKeys = [ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("goalId"), Index("dueAtEpochDay")]
)
data class GoalActionEntity(
    @PrimaryKey val id: String,
    val goalId: String,
    val title: String,
    val completed: Boolean,
    val weight: Double,
    val dueAtEpochDay: Long?
)


@Entity(
    tableName = "planner_tasks",
    foreignKeys = [ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("goalId"), Index("dueAtEpochDay"), Index("completed")]
)
data class PlannerTaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val goalId: String?,
    val dueAtEpochDay: Long?,
    val priority: Int,
    val completed: Boolean,
    @ColumnInfo(defaultValue = "0") val reminderEnabled: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "planner_notes",
    foreignKeys = [ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("goalId"), Index("updatedAt")]
)
data class PlannerNoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    val goalId: String?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "shopping_lists",
    foreignKeys = [ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("goalId"), Index("updatedAt")]
)
data class ShoppingListEntity(
    @PrimaryKey val id: String,
    val title: String,
    val goalId: String?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "shopping_items",
    foreignKeys = [ForeignKey(entity = ShoppingListEntity::class, parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("listId"), Index("checked")]
)
data class ShoppingItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    val title: String,
    val quantity: Double,
    val unit: String,
    val estimatedUnitPrice: Long?,
    val actualUnitPrice: Long?,
    val checked: Boolean,
    @ColumnInfo(defaultValue = "0") val purchased: Boolean = false,
    @ColumnInfo(defaultValue = "''") val purchaseTransactionId: String = "",
    val createdAt: Long
)

@Entity(
    tableName = "goal_progress_history",
    primaryKeys = ["goalId", "recordedAtEpochDay"],
    foreignKeys = [ForeignKey(entity = GoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("recordedAtEpochDay")]
)
data class GoalProgressHistoryEntity(
    val goalId: String,
    val recordedAtEpochDay: Long,
    val outcomePercent: Int?,
    val executionPercent: Int,
    val completedActions: Int,
    val totalActions: Int
)

@Dao
interface GoalsDao {
    @Query("SELECT * FROM goals ORDER BY updatedAt DESC")
    fun observeGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE id = :goalId LIMIT 1")
    suspend fun getGoal(goalId: String): GoalEntity?

    @Query("SELECT COUNT(*) FROM goals WHERE parentId IS NULL AND status = 'ACTIVE'")
    suspend fun countActiveRootGoals(): Int

    @Query("UPDATE goals SET status = :status, updatedAt = :updatedAt WHERE id = :goalId")
    suspend fun updateGoalStatus(goalId: String, status: String, updatedAt: Long)

    @Transaction
    suspend fun updateGoalStatusWithLimit(goalId: String, status: String, updatedAt: Long, allowMultipleActive: Boolean) {
        val current = getGoal(goalId) ?: return
        if (status == "ACTIVE" && current.parentId == null && current.status != "ACTIVE" &&
            !allowMultipleActive && countActiveRootGoals() >= 1) {
            throw IllegalStateException("برای فعال‌کردن این هدف، ابتدا هدف فعال فعلی را تکمیل یا بایگانی کن.")
        }
        updateGoalStatus(goalId, status, updatedAt)
    }

    @Query("SELECT * FROM goal_key_results WHERE goalId = :goalId")
    fun observeKeyResults(goalId: String): Flow<List<GoalKeyResultEntity>>

    @Query("SELECT * FROM goal_actions WHERE goalId = :goalId ORDER BY dueAtEpochDay")
    fun observeActions(goalId: String): Flow<List<GoalActionEntity>>

    @Query("SELECT * FROM goal_key_results WHERE goalId = :goalId")
    suspend fun getKeyResults(goalId: String): List<GoalKeyResultEntity>

    @Query("SELECT * FROM goal_actions WHERE goalId = :goalId")
    suspend fun getActions(goalId: String): List<GoalActionEntity>

    @Query("SELECT * FROM goal_progress_history WHERE goalId = :goalId ORDER BY recordedAtEpochDay ASC")
    fun observeProgressHistory(goalId: String): Flow<List<GoalProgressHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgressHistory(snapshot: GoalProgressHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGoal(goal: GoalEntity)

    @Transaction
    suspend fun insertRootGoalWithLimit(goal: GoalEntity, allowMultipleActive: Boolean) {
        if (!allowMultipleActive && countActiveRootGoals() >= 1) {
            throw IllegalStateException("نسخه رایگان فقط یک هدف فعال هم‌زمان دارد. هدف فعلی را تکمیل یا بایگانی کن.")
        }
        insertGoal(goal)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKeyResult(item: GoalKeyResultEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAction(item: GoalActionEntity)

    @Update
    suspend fun updateGoal(goal: GoalEntity)

    @Update
    suspend fun updateAction(action: GoalActionEntity)

    @Query("DELETE FROM goals WHERE id = :goalId")
    suspend fun deleteGoal(goalId: String)

    @Query("SELECT * FROM planner_tasks ORDER BY completed ASC, dueAtEpochDay IS NULL, dueAtEpochDay")
    fun observeTasks(): Flow<List<PlannerTaskEntity>>

    @Query("SELECT * FROM planner_tasks WHERE completed = 0 AND reminderEnabled = 1 AND dueAtEpochDay IS NOT NULL")
    suspend fun getTasksWithReminders(): List<PlannerTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: PlannerTaskEntity)

    @Query("DELETE FROM planner_tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("UPDATE planner_tasks SET completed = :completed, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTaskCompleted(id: String, completed: Boolean, updatedAt: Long)

    @Query("SELECT * FROM planner_notes ORDER BY updatedAt DESC")
    fun observeNotes(): Flow<List<PlannerNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: PlannerNoteEntity)

    @Query("DELETE FROM planner_notes WHERE id = :id")
    suspend fun deleteNote(id: String)

    @Query("SELECT * FROM shopping_lists ORDER BY updatedAt DESC")
    fun observeShoppingLists(): Flow<List<ShoppingListEntity>>

    @Query("SELECT * FROM shopping_lists WHERE id = :id LIMIT 1")
    suspend fun getShoppingList(id: String): ShoppingListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingList(list: ShoppingListEntity)

    @Query("DELETE FROM shopping_lists WHERE id = :id")
    suspend fun deleteShoppingList(id: String)

    @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY checked ASC, title COLLATE NOCASE")
    fun observeShoppingItems(listId: String): Flow<List<ShoppingItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItem(item: ShoppingItemEntity)

    @Query("SELECT * FROM shopping_items WHERE id = :id LIMIT 1")
    suspend fun getShoppingItem(id: String): ShoppingItemEntity?

    @Query("UPDATE shopping_items SET actualUnitPrice = :price WHERE id = :id")
    suspend fun updateActualPrice(id: String, price: Long?)

    @Query("UPDATE shopping_items SET purchased = 1, checked = 1, purchaseTransactionId = :transactionId WHERE id = :id AND purchased = 0")
    suspend fun markShoppingItemPurchased(id: String, transactionId: String): Int

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteShoppingItem(id: String)
}

@Database(
    entities = [
        GoalEntity::class, GoalKeyResultEntity::class, GoalActionEntity::class,
        PlannerTaskEntity::class, PlannerNoteEntity::class,
        ShoppingListEntity::class, ShoppingItemEntity::class, GoalProgressHistoryEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class GoalsDatabase : RoomDatabase() {
    abstract fun goalsDao(): GoalsDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS planner_tasks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, description TEXT NOT NULL, goalId TEXT, dueAtEpochDay INTEGER, priority INTEGER NOT NULL, completed INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(goalId) REFERENCES goals(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_planner_tasks_goalId ON planner_tasks(goalId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_planner_tasks_dueAtEpochDay ON planner_tasks(dueAtEpochDay)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_planner_tasks_completed ON planner_tasks(completed)")
                db.execSQL("CREATE TABLE IF NOT EXISTS planner_notes (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, body TEXT NOT NULL, goalId TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(goalId) REFERENCES goals(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_planner_notes_goalId ON planner_notes(goalId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_planner_notes_updatedAt ON planner_notes(updatedAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS shopping_lists (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, goalId TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(goalId) REFERENCES goals(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_lists_goalId ON shopping_lists(goalId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_lists_updatedAt ON shopping_lists(updatedAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS shopping_items (id TEXT NOT NULL PRIMARY KEY, listId TEXT NOT NULL, title TEXT NOT NULL, quantity REAL NOT NULL, unit TEXT NOT NULL, estimatedUnitPrice INTEGER, actualUnitPrice INTEGER, checked INTEGER NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(listId) REFERENCES shopping_lists(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_items_listId ON shopping_items(listId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_items_checked ON shopping_items(checked)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE planner_tasks ADD COLUMN reminderEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shopping_items ADD COLUMN purchased INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shopping_items ADD COLUMN purchaseTransactionId TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS goal_progress_history (goalId TEXT NOT NULL, recordedAtEpochDay INTEGER NOT NULL, outcomePercent INTEGER, executionPercent INTEGER NOT NULL, completedActions INTEGER NOT NULL, totalActions INTEGER NOT NULL, PRIMARY KEY(goalId, recordedAtEpochDay), FOREIGN KEY(goalId) REFERENCES goals(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_progress_history_recordedAtEpochDay ON goal_progress_history(recordedAtEpochDay)")
            }
        }

        @Volatile private var instance: GoalsDatabase? = null

        fun closeForRestore() = synchronized(this) {
            instance?.close()
            instance = null
        }

        fun get(context: Context): GoalsDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                GoalsDatabase::class.java,
                "chobkhat_goals.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
