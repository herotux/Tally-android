package app.chobkhat.goals.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalAnalyticsTest {
    @Test
    fun forecastWaitsForThreeDistinctOutcomeSamples() {
        val result = GoalAnalytics.forecast(
            listOf(GoalProgressHistoryPoint(10, 10, 20), GoalProgressHistoryPoint(11, 20, 40)),
            12
        )
        assertNull(result.projectedFinishDay)
        assertEquals("داده کافی نیست", result.confidenceLabel)
    }

    @Test
    fun positiveHistoricalPaceProjectsCompletionDate() {
        val result = GoalAnalytics.forecast(
            listOf(
                GoalProgressHistoryPoint(1, 20, 10),
                GoalProgressHistoryPoint(8, 40, 30),
                GoalProgressHistoryPoint(15, 60, 50)
            ),
            15
        )
        assertEquals(20.0, result.weeklyOutcomeChange!!, 0.01)
        assertEquals(29L, result.projectedFinishDay)
    }

    @Test
    fun insightWarnsWhenProjectionMissesDeadline() {
        val forecast = GoalForecast(3, 1.0, 200L, "برآورد اولیه")
        assertTrue(GoalAnalytics.insight(60, 40, 150L, forecast, 100L).contains("بعد از موعد"))
    }
}
