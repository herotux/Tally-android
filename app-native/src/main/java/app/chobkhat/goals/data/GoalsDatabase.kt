package app.chobkhat.goals.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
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

@Dao
interface GoalsDao {
    @Query("SELECT * FROM goals WHERE status != 'ARCHIVED' ORDER BY updatedAt DESC")
    fun observeGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE id = :goalId LIMIT 1")
    suspend fun getGoal(goalId: String): GoalEntity?

    @Query("SELECT * FROM goal_key_results WHERE goalId = :goalId")
    fun observeKeyResults(goalId: String): Flow<List<GoalKeyResultEntity>>

    @Query("SELECT * FROM goal_actions WHERE goalId = :goalId ORDER BY dueAtEpochDay")
    fun observeActions(goalId: String): Flow<List<GoalActionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGoal(goal: GoalEntity)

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
}

@Database(
    entities = [GoalEntity::class, GoalKeyResultEntity::class, GoalActionEntity::class],
    version = 1,
    exportSchema = true
)
abstract class GoalsDatabase : RoomDatabase() {
    abstract fun goalsDao(): GoalsDao

    companion object {
        @Volatile private var instance: GoalsDatabase? = null

        fun get(context: Context): GoalsDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                GoalsDatabase::class.java,
                "chobkhat_goals.db"
            ).build().also { instance = it }
        }
    }
}
