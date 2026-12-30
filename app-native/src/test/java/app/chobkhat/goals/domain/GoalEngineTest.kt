package app.chobkhat.goals.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalEngineTest {
    @Test
    fun completedActionsDoNotPretendTheOutcomeWasAchieved() {
        val goal = GoalSnapshot(id = "g1", title = "Save for a car")
        val actions = listOf(
            ActionSnapshot("a1", "g1", "Open savings account", true),
            ActionSnapshot("a2", "g1", "Compare prices", true)
        )

        val progress = GoalEngine.calculate(goal, emptyList(), actions, todayEpochDay = 100)

        assertEquals(100, progress.executionPercent)
        assertNull(progress.outcomePercent)
        assertNull(progress.combinedPercent)
    }

    @Test
    fun weightedKeyResultsDetermineOutcomeProgress() {
        val goal = GoalSnapshot(id = "g1", title = "Build emergency fund")
        val metrics = listOf(
            KeyResultSnapshot("m1", "g1", "Savings", GoalMetricKind.NUMERIC, targetValue = 100.0, currentValue = 50.0, weight = 3.0),
            KeyResultSnapshot("m2", "g1", "Open account", GoalMetricKind.BOOLEAN, completed = true, weight = 1.0)
        )

        val progress = GoalEngine.calculate(goal, metrics, emptyList(), todayEpochDay = 100)

        assertEquals(63, progress.outcomePercent)
        assertEquals(0, progress.executionPercent)
    }

    @Test
    fun overdueActiveGoalIsFlaggedUntilOutcomeIsComplete() {
        val goal = GoalSnapshot(id = "g1", title = "Pay debt", dueAtEpochDay = 50)
        val progress = GoalEngine.calculate(goal, emptyList(), emptyList(), todayEpochDay = 51)

        assertTrue(progress.isOverdue)
    }

    @Test
    fun completedGoalIsNotFlaggedAsOverdue() {
        val goal = GoalSnapshot(
            id = "g1",
            title = "Pay debt",
            status = GoalStatus.COMPLETED,
            dueAtEpochDay = 50
        )
        val progress = GoalEngine.calculate(goal, emptyList(), emptyList(), todayEpochDay = 51)

        assertFalse(progress.isOverdue)
    }
}
