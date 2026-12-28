package com.example.phoneai

import java.util.Locale

data class PlannedAction(val type: Type, val value: String) {
    enum class Type {
        OPEN_APP,
        OPEN_SETTINGS,
        WEB_SEARCH,
        SET_TIMER,
        SET_REMINDER,
        PREPARE_SMS,
        PREPARE_WHATSAPP,
        DIAL_PHONE
    }
}

data class ActionPlan(val actions: List<PlannedAction>) {
    fun summary(): String = actions.mapIndexed { index, action ->
        "${index + 1}. ${when (action.type) {
            PlannedAction.Type.OPEN_APP -> "Open ${action.value}"
            PlannedAction.Type.OPEN_SETTINGS -> "Open Android Settings"
            PlannedAction.Type.WEB_SEARCH -> "Open web results for “${action.value}”"
            PlannedAction.Type.SET_TIMER -> "Set a ${action.value}-minute timer"
            PlannedAction.Type.SET_REMINDER -> {
                val minutes = action.value.substringBefore('\n')
                val reminder = action.value.substringAfter('\n')
                "Open a $minutes-minute clock reminder: $reminder"
            }
            PlannedAction.Type.PREPARE_SMS -> "Prepare an SMS to ${action.value.substringBefore('\n')}"
            PlannedAction.Type.PREPARE_WHATSAPP -> "Prepare a WhatsApp message to ${action.value.substringBefore('\n')}"
            PlannedAction.Type.DIAL_PHONE -> "Open the dialer for ${action.value}"
        }}"
    }.joinToString("\n")
}

object ActionPlanner {
    private val appPattern = Regex(
        """(?i)\b(?:open|launch|start|khol(?:o)?)\s+([A-Za-z0-9][A-Za-z0-9 ._-]{0,30}?)(?=,|\s+(?:and|then|find|search|watch|look up|prepare|set|start a timer|timer|settings)\b|$)"""
    )
    private val searchPattern = Regex(
        """(?i)\b(?:find|search(?:\s+for)?|look\s+up|watch)\s+(.+?)(?=\s+(?:and|then|also|set|prepare|start)\b|$)"""
    )
    private val timerPattern = Regex(
        """(?i)\b(\d{1,3})[- ]?(minutes?|mins?|min|hours?|hrs?|hr|मिनट|घंटे)\b"""
    )
    private val settingsPattern = Regex(
        """(?i)\b(?:open|go to|show)\s+(?:android\s+)?settings\b"""
    )
    private val smsPattern = Regex(
        """(?i)\b(?:(?:send|text|bhejo)\s+(?:an?\s+)?(?:sms|text message|message)|sms\s+bhejo)\s+(?:to|par|ko)?\s*(\+?\d[\d ()-]{5,})\s*:\s*(.+)$"""
    )
    private val whatsappPattern = Regex(
        """(?i)\b(?:send\s+)?whatsapp(?:\s+message)?\s+(?:to|par|ko)?\s*(\+?\d[\d ()-]{5,})\s*:\s*(.+)$"""
    )
    private val callPattern = Regex(
        """(?i)\b(?:call|dial|phone)\s+(\+?\d[\d ()-]{5,})"""
    )
    private val reminderPattern = Regex(
        """(?i)\bremind\s+me\s+in\s+(\d{1,3})\s*(?:minutes?|mins?|min)\s+to\s+(.+)$"""
    )

    fun parse(command: String): ActionPlan? {
        val actions = mutableListOf<Pair<Int, PlannedAction>>()
        val sms = smsPattern.find(command)
        val whatsapp = whatsappPattern.find(command)
        val call = callPattern.find(command)
        val reminder = reminderPattern.find(command)
        if (sms != null) {
            actions.add(sms.range.first to PlannedAction(PlannedAction.Type.PREPARE_SMS, payload(sms)))
        }
        if (whatsapp != null) {
            actions.add(whatsapp.range.first to PlannedAction(PlannedAction.Type.PREPARE_WHATSAPP, payload(whatsapp)))
        }
        if (call != null) {
            actions.add(call.range.first to PlannedAction(PlannedAction.Type.DIAL_PHONE, normalizeNumber(call.groupValues[1])))
        }
        if (reminder != null) {
            val reminderMinutes = reminder.groupValues[1].toIntOrNull()
            if (reminderMinutes == null || reminderMinutes !in 1..180) return null
            actions.add(
                reminder.range.first to PlannedAction(
                    PlannedAction.Type.SET_REMINDER,
                    "$reminderMinutes\n${reminder.groupValues[2].trim()}"
                )
            )
        }
        if (settingsPattern.containsMatchIn(command)) {
            actions.add(settingsPattern.find(command)!!.range.first to PlannedAction(PlannedAction.Type.OPEN_SETTINGS, ""))
        }
        val app = appPattern.find(command)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')
        val startsTimer = Regex("""(?i)\bstart\s+(?:a\s+)?(?:timer|\d)""").containsMatchIn(command)
        if (app != null && !app.equals("settings", ignoreCase = true) &&
            !startsTimer &&
            !(settingsPattern.containsMatchIn(command) && app.equals("android", ignoreCase = true))) {
            actions.add(appPattern.find(command)!!.range.first to PlannedAction(PlannedAction.Type.OPEN_APP, app))
        }
        val search = searchPattern.find(command)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')
        if (search != null) {
            actions.add(searchPattern.find(command)!!.range.first to PlannedAction(PlannedAction.Type.WEB_SEARCH, search))
        }
        val duration = timerPattern.find(command)?.groupValues?.let { groups ->
            val amount = groups[1].toIntOrNull() ?: return@let null
            when (groups[2].lowercase(Locale.ROOT)) {
                "hour", "hours", "hr", "hrs", "घंटे" -> amount * 60
                else -> amount
            }
        }
        if (duration != null && duration in 1..180 && reminder == null) {
            actions.add(timerPattern.find(command)!!.range.first to PlannedAction(PlannedAction.Type.SET_TIMER, duration.toString()))
        }
        if (duration != null && duration !in 1..180) return null

        val containsUnparsedSensitiveAction =
            (Regex("""(?i)\b(?:send|sms|text message|whatsapp)\b""").containsMatchIn(command) &&
                sms == null && whatsapp == null) ||
                (Regex("""(?i)\b(?:call|dial|phone)\b""").containsMatchIn(command) && call == null) ||
                (Regex("""(?i)\b(?:remind|reminder|alarm)\b""").containsMatchIn(command) && reminder == null) ||
                Regex("""(?i)\bemail\b""").containsMatchIn(command)
        if (containsUnparsedSensitiveAction) return null

        val explicitCommand = Regex(
            """(?i)^\s*(?:rj[, ]*)?(?:please\s+)?(?:open|launch|start|find|search|look up|watch|set|prepare|send|text|whatsapp|call|dial|phone|go to|show|sms|bhejo|khol(?:o)?|lagao)\b"""
        ).containsMatchIn(command) || sms != null || whatsapp != null || call != null || reminder != null ||
            (duration != null && Regex("""(?i)\b(?:timer|lagao|set)\b""").containsMatchIn(command))
        val orderedActions = actions.sortedBy { it.first }.map { it.second }
        return orderedActions.takeIf { it.isNotEmpty() && explicitCommand }?.let(::ActionPlan)
    }

    private fun payload(match: MatchResult): String =
        "${normalizeNumber(match.groupValues[1])}\n${match.groupValues[2].trim()}"

    private fun normalizeNumber(value: String): String = value.filter { it.isDigit() || it == '+' }
}
