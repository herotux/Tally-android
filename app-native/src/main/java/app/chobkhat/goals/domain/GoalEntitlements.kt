package app.chobkhat.goals.domain

/**
 * Billing-agnostic capability boundary.
 *
 * The engine and stored goal data never depend on a payment provider. A future
 * Play Billing / regional billing adapter can implement GoalEntitlementProvider.
 */
enum class GoalCapability {
    BASIC_GOALS,
    BASIC_ACTIONS,
    BASIC_RESULT_METRICS,
    MANDALA_VIEW,
    MULTIPLE_ACTIVE_GOALS,
    ADVANCED_PLANNING,
    ADVANCED_ANALYTICS,
    PREMIUM_TEMPLATES,
    COLLABORATION
}

data class GoalEntitlements(
    val capabilities: Set<GoalCapability>,
    val expiresAtEpochMillis: Long? = null,
    val isLifetime: Boolean = false
) {
    fun allows(capability: GoalCapability, nowEpochMillis: Long = System.currentTimeMillis()): Boolean {
        if (capability !in capabilities) return false
        return isLifetime || expiresAtEpochMillis == null || nowEpochMillis < expiresAtEpochMillis
    }

    companion object {
        val FREE = GoalEntitlements(
            setOf(
                GoalCapability.BASIC_GOALS,
                GoalCapability.BASIC_ACTIONS,
                GoalCapability.BASIC_RESULT_METRICS,
                GoalCapability.MANDALA_VIEW
            )
        )
    }
}

fun interface GoalEntitlementProvider {
    suspend fun currentEntitlements(): GoalEntitlements
}
