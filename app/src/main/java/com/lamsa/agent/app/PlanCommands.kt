package com.lamsa.agent.app

/** Recognises "go ahead" typed by the user, so plan mode is left instead of planning again. */
object PlanCommands {
    private val execute = Regex(
        """^\s*(?:ابدأ\s+التنفيذ|ابدا\s+التنفيذ|نفّذ|نفذ|تنفيذ|طبّق|طبق|execute|run|implement|go ahead)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )

    private val plan = Regex(
        """^\s*(?:خطط\s+أول|خطط\s+اول|خطة\s+أول|خطة\s+اول|plan\s+first|plan\s+please)""",
        RegexOption.IGNORE_CASE,
    )

    fun isExecute(text: String): Boolean = text.length <= 80 && execute.containsMatchIn(text)
    fun isPlan(text: String): Boolean = text.length <= 80 && plan.containsMatchIn(text)
}
