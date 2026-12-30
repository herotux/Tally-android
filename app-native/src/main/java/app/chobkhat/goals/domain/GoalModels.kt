package app.chobkhat.goals.domain

import kotlin.math.roundToInt

/**
 * Goal Engine v1: deliberately independent from Compose, Android and persistence.
 * Progress is split into outcome, execution and schedule so completed tasks never
 * masquerade as achieved results.
 */
enum class GoalMetricKind { NUMERIC, MILESTONE, BOOLEAN, HABIT }
enum class GoalStatus { ACTIVE, PAUSED, COMPLETED, ARCHIVED }

data class GoalSnapshot(
    val id: String,
    val parentId: String? = null,
    val title: String,
    val description: String = "",
    val status: GoalStatus = GoalStatus.ACTIVE,
    val weight: Double = 1.0,
    val startAtEpochDay: Long? = null,
    val dueAtEpochDay: Long? = null
)

data class KeyResultSnapshot(
    val id: String,
    val goalId: String,
    val title: String,
    val kind: GoalMetricKind,
    val startValue: Double = 0.0,
    val targetValue: Double = 1.0,
    val currentValue: Double = 0.0,
    val weight: Double = 1.0,
    val completed: Boolean = false
)

data class ActionSnapshot(
    val id: String,
    val goalId: String,
    val title: String,
    val completed: Boolean,
    val weight: Double = 1.0,
    val dueAtEpochDay: Long? = null
)

data class GoalProgress(
    val outcomePercent: Int?,
    val executionPercent: Int,
    val combinedPercent: Int?,
    val completedActions: Int,
    val totalActions: Int,
    val isOverdue: Boolean
)

object GoalEngine {
    fun metricProgress(metric: KeyResultSnapshot): Double = when (metric.kind) {
        GoalMetricKind.BOOLEAN -> if (metric.completed) 1.0 else 0.0
        GoalMetricKind.MILESTONE -> if (metric.completed) 1.0 else 0.0
        GoalMetricKind.HABIT -> ratio(metric.currentValue, metric.targetValue)
        GoalMetricKind.NUMERIC -> {
            val span = metric.targetValue - metric.startValue
            if (span == 0.0) if (metric.currentValue >= metric.targetValue) 1.0 else 0.0
            else ratio((metric.currentValue - metric.startValue) / span, 1.0)
        }
    }

    fun calculate(
        goal: GoalSnapshot,
        keyResults: List<KeyResultSnapshot>,
        actions: List<ActionSnapshot>,
        todayEpochDay: Long
    ): GoalProgress {
        val validMetrics = keyResults.filter { it.weight > 0.0 }
        val outcome = if (validMetrics.isEmpty()) null else {
            val weightTotal = validMetrics.sumOf { it.weight }
            (validMetrics.sumOf { metricProgress(it).coerceIn(0.0, 1.0) * it.weight } / weightTotal)
                .toPercent()
        }
        val validActions = actions.filter { it.weight > 0.0 }
        val actionWeight = validActions.sumOf { it.weight }
        val execution = if (actionWeight == 0.0) 0 else
            (validActions.filter { it.completed }.sumOf { it.weight } / actionWeight).toPercent()
        val combined = outcome
        return GoalProgress(
            outcomePercent = outcome,
            executionPercent = execution,
            combinedPercent = combined,
            completedActions = actions.count { it.completed },
            totalActions = actions.size,
            isOverdue = goal.status == GoalStatus.ACTIVE &&
                goal.dueAtEpochDay != null && todayEpochDay > goal.dueAtEpochDay &&
                (outcome ?: execution) < 100
        )
    }

    private fun ratio(value: Double, target: Double): Double =
        if (target <= 0.0) 0.0 else (value / target).coerceIn(0.0, 1.0)

    private fun Double.toPercent(): Int = (this * 100.0).roundToInt().coerceIn(0, 100)
}
