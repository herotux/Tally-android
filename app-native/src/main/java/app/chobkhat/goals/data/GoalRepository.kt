package app.chobkhat.goals.data

import app.chobkhat.goals.domain.ActionSnapshot
import app.chobkhat.goals.domain.GoalMetricKind
import app.chobkhat.goals.domain.GoalCapability
import app.chobkhat.goals.domain.GoalEntitlementProvider
import app.chobkhat.goals.domain.GoalEntitlements
import app.chobkhat.goals.domain.GoalSnapshot
import app.chobkhat.goals.domain.GoalStatus
import app.chobkhat.goals.domain.KeyResultSnapshot
import app.chobkhat.goals.domain.GoalEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class GoalRepository(
    private val dao: GoalsDao,
    private val entitlementProvider: GoalEntitlementProvider = GoalEntitlementProvider { GoalEntitlements.FREE }
) {
    fun observeGoals(): Flow<List<GoalSnapshot>> = dao.observeGoals().map { rows ->
        rows.map { it.toSnapshot() }
    }

    fun observeKeyResults(goalId: String): Flow<List<KeyResultSnapshot>> =
        dao.observeKeyResults(goalId).map { rows -> rows.map { it.toSnapshot() } }

    fun observeActions(goalId: String): Flow<List<ActionSnapshot>> =
        dao.observeActions(goalId).map { rows -> rows.map { it.toSnapshot() } }

    fun observeProgressHistory(goalId: String): Flow<List<GoalProgressHistoryEntity>> =
        dao.observeProgressHistory(goalId)

    suspend fun recordProgressSnapshot(goalId: String) {
        val goal = dao.getGoal(goalId) ?: return
        val metrics = dao.getKeyResults(goalId).map { it.toSnapshot() }
        val actions = dao.getActions(goalId).map { it.toSnapshot() }
        val day = localEpochDay()
        val progress = GoalEngine.calculate(goal.toSnapshot(), metrics, actions, day)
        dao.upsertProgressHistory(
            GoalProgressHistoryEntity(
                goalId = goalId,
                recordedAtEpochDay = day,
                outcomePercent = progress.outcomePercent,
                executionPercent = progress.executionPercent,
                completedActions = progress.completedActions,
                totalActions = progress.totalActions
            )
        )
    }

    suspend fun createGoal(title: String, description: String = "", dueAtEpochDay: Long? = null): String {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val entitlements = entitlementProvider.currentEntitlements()
        val allowMultiple = entitlements.allows(GoalCapability.MULTIPLE_ACTIVE_GOALS)
        dao.insertRootGoalWithLimit(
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
            ),
            allowMultipleActive = allowMultiple
        )
        recordProgressSnapshot(id)
        return id
    }

    suspend fun setGoalStatus(goalId: String, status: GoalStatus) {
        require(status == GoalStatus.ACTIVE || status == GoalStatus.COMPLETED || status == GoalStatus.ARCHIVED)
        val entitlements = entitlementProvider.currentEntitlements()
        dao.updateGoalStatusWithLimit(
            goalId, status.name, System.currentTimeMillis(),
            entitlements.allows(GoalCapability.MULTIPLE_ACTIVE_GOALS)
        )
        recordProgressSnapshot(goalId)
    }

    suspend fun addNumericKeyResult(goalId: String, title: String, targetValue: Double) {
        require(targetValue.isFinite() && targetValue > 0.0) { "Target must be a finite positive number." }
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
        recordProgressSnapshot(goalId)
    }

    suspend fun updateKeyResultProgress(item: KeyResultSnapshot, currentValue: Double) {
        require(currentValue.isFinite()) { "Current value must be finite." }
        dao.upsertKeyResult(
            GoalKeyResultEntity(
                id = item.id, goalId = item.goalId, title = item.title,
                kind = item.kind.name, startValue = item.startValue,
                targetValue = item.targetValue, currentValue = currentValue,
                weight = item.weight, completed = item.completed
            )
        )
        recordProgressSnapshot(item.goalId)
    }

    suspend fun createSubgoal(parentId: String, title: String, description: String = ""): String {
        require(dao.getGoal(parentId) != null) { "Parent goal does not exist." }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.insertGoal(
            GoalEntity(
                id = id, parentId = parentId, title = title.trim(),
                description = description.trim(), status = GoalStatus.ACTIVE.name,
                weight = 1.0, startAtEpochDay = null, dueAtEpochDay = null,
                createdAt = now, updatedAt = now
            )
        )
        return id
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
        recordProgressSnapshot(goalId)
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
        recordProgressSnapshot(action.goalId)
    }

    private fun localEpochDay(): Long {
        val local = Calendar.getInstance()
        return GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }.timeInMillis / 86_400_000L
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
