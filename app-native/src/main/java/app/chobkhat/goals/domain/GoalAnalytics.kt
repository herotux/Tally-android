package app.chobkhat.goals.domain

import kotlin.math.ceil

data class GoalProgressHistoryPoint(val day: Long, val outcomePercent: Int?, val executionPercent: Int)
data class GoalForecast(val sampleCount: Int, val weeklyOutcomeChange: Double?, val projectedFinishDay: Long?, val confidenceLabel: String)

object GoalAnalytics {
    fun forecast(points: List<GoalProgressHistoryPoint>, todayEpochDay: Long): GoalForecast {
        val samples = points.filter { it.outcomePercent != null }.distinctBy { it.day }.sortedBy { it.day }.takeLast(30)
        if (samples.size < 3) return GoalForecast(samples.size, null, null, "داده کافی نیست")
        val xMean = samples.map { it.day.toDouble() }.average()
        val yMean = samples.map { it.outcomePercent!!.toDouble() }.average()
        val denominator = samples.sumOf { (it.day - xMean) * (it.day - xMean) }
        if (denominator <= 0.0) return GoalForecast(samples.size, null, null, "داده کافی نیست")
        val slope = samples.sumOf { (it.day - xMean) * (it.outcomePercent!!.toDouble() - yMean) } / denominator
        val current = samples.last().outcomePercent!!.toDouble()
        val finish = if (slope <= 0.0001 || current >= 100.0) null else todayEpochDay + ceil((100.0 - current) / slope).toLong()
        val confidence = when { samples.size >= 14 -> "اطمینان بهتر"; samples.size >= 7 -> "اطمینان متوسط"; else -> "برآورد اولیه" }
        return GoalForecast(samples.size, slope * 7.0, finish, confidence)
    }

    fun insight(outcome: Int?, execution: Int, dueDay: Long?, forecast: GoalForecast, today: Long): String {
        if (outcome == null) return "برای تحلیل نتیجه، یک شاخص قابل‌اندازه‌گیری تعریف کن."
        if (dueDay != null && today > dueDay && outcome < 100) return "از موعد هدف عبور کرده‌ای؛ موعد یا مقدار هدف را بازبینی کن."
        if (forecast.projectedFinishDay != null && dueDay != null && forecast.projectedFinishDay > dueDay)
            return "با سرعت فعلی، رسیدن به هدف بعد از موعد پیش‌بینی می‌شود؛ برنامه را اصلاح کن."
        if (execution >= outcome + 20) return "اقدام‌ها جلوتر از نتیجه‌اند؛ اثر واقعی فعالیت‌ها را بررسی کن."
        if (forecast.weeklyOutcomeChange != null && forecast.weeklyOutcomeChange <= 0.0)
            return "روند نتیجه متوقف یا نزولی است؛ اقدام مؤثرتری انتخاب کن."
        if (forecast.projectedFinishDay != null) return "روند فعلی مثبت است؛ با حفظ همین سرعت به هدف نزدیک می‌شوی."
        return "برای پیش‌بینی دقیق‌تر، مقدار شاخص را در چند روز متفاوت ثبت کن."
    }
}
