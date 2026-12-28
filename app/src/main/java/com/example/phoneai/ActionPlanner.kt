package com.example.phoneai

data class PlannedAction(val type: Type, val value: String) {
    enum class Type { OPEN_APP, WEB_SEARCH, SET_TIMER }
}

data class ActionPlan(val actions: List<PlannedAction>) {
    fun summary(): String = actions.mapIndexed { index, action ->
        "${index + 1}. ${when (action.type) {
            PlannedAction.Type.OPEN_APP -> "Open ${action.value}"
            PlannedAction.Type.WEB_SEARCH -> "Search the web for “${action.value}”"
            PlannedAction.Type.SET_TIMER -> "Set a ${action.value}-minute timer"
        }}"
    }.joinToString("\n")
}

object ActionPlanner {
    private val appPattern = Regex(
        """(?i)\b(?:open|launch|start)\s+([A-Za-z0-9][A-Za-z0-9 ._-]{0,30}?)(?=,|\s+(?:and|then|find|search|watch|look up|prepare|set|start a timer)\b|$)"""
    )
    private val searchPattern = Regex(
        """(?i)\b(?:find|search(?:\s+for)?|look\s+up|watch)\s+(.+?)(?=\s+(?:and|then|also|set|prepare|start)\b|$)"""
    )
    private val timerPattern = Regex("""(?i)\b(\d{1,3})[- ]?(?:minutes?|mins?|मिनट)\b""")

    fun parse(command: String): ActionPlan? {
        val actions = mutableListOf<PlannedAction>()
        val app = appPattern.find(command)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')
        val search = searchPattern.find(command)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')
        val minutes = timerPattern.find(command)?.groupValues?.get(1)?.toIntOrNull()
        if (app != null) actions.add(PlannedAction(PlannedAction.Type.OPEN_APP, app))
        if (search != null) actions.add(PlannedAction(PlannedAction.Type.WEB_SEARCH, search))
        if (minutes != null && minutes in 1..180) {
            actions.add(PlannedAction(PlannedAction.Type.SET_TIMER, minutes.toString()))
        }
        val hasPlanLanguage = Regex(
            """(?i)\b(?:and|then|after that|prepare|study session|timer)\b|फिर|और"""
        ).containsMatchIn(command)
        return actions.takeIf { hasPlanLanguage && it.size >= 2 }?.let(::ActionPlan)
    }
}
