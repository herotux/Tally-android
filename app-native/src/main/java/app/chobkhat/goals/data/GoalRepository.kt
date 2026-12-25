package app.chobkhat.goals.data

import app.chobkhat.goals.domain.ActionSnapshot
import app.chobkhat.goals.domain.GoalMetricKind
import app.chobkhat.goals.domain.GoalSnapshot
import app.chobkhat.goals.domain.GoalStatus
import app.chobkhat.goals.domain.KeyResultSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class GoalRepository(private val dao: GoalsDao) {
    fun observeGoals(): Flow<List<GoalSnapshot>> = dao.observeGoals().map { rows ->
        rows.map { it.toSnapshot() }
    }

    fun observeKeyResults(goalId: String): Flow<List<KeyResultSnapshot>> =
        dao.observeKeyResults(goalId).map { rows -> rows.map { it.toSnapshot() } }

    fun observeActions(goalId: String): Flow<List<ActionSnapshot>> =
        dao.observeActions(goalId).map { rows -> rows.map { it.toSnapshot() } }

    suspend fun createGoal(title: String, description: String = "", dueAtEpochDay: Long? = null): String {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.insertGoal(
            GoalEntity(
                id = id,
                parentId = null,
                title = title.trim(),
                description = description.trim(),
                status = GoalStatus.ACTIVE.name,
                weight = 1.0,
                startAtEpochDay = null,
                dueAtEpochDay = dueAtEpochDay,
                createdAt = now,
                updatedAt = now
            )
        )
        return id
    }

    suspend fun addNumericKeyResult(goalId: String, title: String, targetValue: Double) {
        dao.upsertKeyResult(
            GoalKeyResultEntity(
                id = UUID.randomUUID().toString(),
                goalId = goalId,
                title = title.trim(),
                kind = GoalMetricKind.NUMERIC.name,
                startValue = 0.0,
                targetValue = targetValue.coerceAtLeast(0.000001),
                currentValue = 0.0,
                weight = 1.0,
                completed = false
            )
        )
    }

    suspend fun updateKeyResultProgress(item: KeyResultSnapshot, currentValue: Double) {
        dao.upsertKeyResult(
            GoalKeyResultEntity(
                id = item.id, goalId = item.goalId, title = item.title,
                kind = item.kind.name, startValue = item.startValue,
                targetValue = item.targetValue, currentValue = currentValue,
                weight = item.weight, completed = item.completed
            )
        )
    }

    suspend fun addAction(goalId: String, title: String) {
        dao.upsertAction(
            GoalActionEntity(
                id = UUID.randomUUID().toString(),
                goalId = goalId,
                title = title.trim(),
                completed = false,
                weight = 1.0,
                dueAtEpochDay = null
            )
        )
    }

    suspend fun setActionCompleted(action: ActionSnapshot, completed: Boolean) {
        dao.updateAction(
            GoalActionEntity(
                id = action.id,
                goalId = action.goalId,
                title = action.title,
                completed = completed,
                weight = action.weight,
                dueAtEpochDay = action.dueAtEpochDay
            )
        )
    }

    private fun GoalEntity.toSnapshot() = GoalSnapshot(
        id = id, parentId = parentId, title = title, description = description,
        status = runCatching { GoalStatus.valueOf(status) }.getOrDefault(GoalStatus.ACTIVE),
        weight = weight, startAtEpochDay = startAtEpochDay, dueAtEpochDay = dueAtEpochDay
    )

    private fun GoalKeyResultEntity.toSnapshot() = KeyResultSnapshot(
        id = id, goalId = goalId, title = title,
        kind = runCatching { GoalMetricKind.valueOf(kind) }.getOrDefault(GoalMetricKind.NUMERIC),
        startValue = startValue, targetValue = targetValue, currentValue = currentValue,
        weight = weight, completed = completed
    )

    private fun GoalActionEntity.toSnapshot() = ActionSnapshot(
        id = id, goalId = goalId, title = title, completed = completed,
        weight = weight, dueAtEpochDay = dueAtEpochDay
    )
}
