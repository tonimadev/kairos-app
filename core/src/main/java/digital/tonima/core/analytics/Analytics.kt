package digital.tonima.core.analytics

interface Analytics {
    fun logEvent(
        name: String,
        params: Map<String, Any?> = emptyMap(),
    )

    fun logScreenView(
        screenName: String,
        screenClass: String? = null,
    ) {}

    fun setUserProperty(
        name: String,
        value: String?,
    ) {}

    companion object {
        const val EVENT_ALARM_SNOOZE = "alarm_snooze"
        const val EVENT_ALARM_STOP = "alarm_stop"
        const val EVENT_ALARM_FIRED = "alarm_fired"
        const val EVENT_JOIN_MEETING = "join_meeting"
        const val EVENT_ALARM_TOGGLE = "alarm_toggle"
        const val EVENT_GLOBAL_ALARM_TOGGLE = "global_alarm_toggle"
        const val EVENT_VIBRATE_TOGGLE = "vibrate_toggle"
        const val EVENT_ALL_DAY_ALARM_TOGGLE = "all_day_alarm_toggle"
        const val EVENT_LOCATION_ALARM_TOGGLE = "location_alarm_toggle"
        const val EVENT_CALENDAR_FILTER_TOGGLE = "calendar_filter_toggle"
        const val EVENT_EVENT_CREATED = "event_created"
        const val EVENT_AI_ASK = "ai_ask"
        const val EVENT_AI_BRIEFING = "ai_briefing_generated"
        const val EVENT_AI_SPEAK = "ai_speak"
        const val EVENT_UPGRADE_REQUEST = "upgrade_request"
        const val EVENT_UPGRADE_IA_REQUEST = "upgrade_ia_request"
        const val EVENT_RATE_NOW = "rate_now"
        const val EVENT_RATE_LATER = "rate_later"
        const val EVENT_RATE_NEVER = "rate_never"
        const val EVENT_ALARM_OFFSET_CHANGED = "alarm_offset_changed"
        const val EVENT_SNOOZE_TIME_CHANGED = "snooze_time_changed"
        const val EVENT_TRANSPORT_MODE_CHANGED = "transport_mode_changed"
        const val EVENT_PERMISSION_PROMPT_SHOWN = "permission_prompt_shown"
        const val EVENT_PERMISSION_SKIPPED = "permission_skipped"
        const val EVENT_GOOGLE_SIGN_IN_STARTED = "gcal_sign_in_started"
        const val EVENT_GOOGLE_SIGN_IN_SUCCESS = "gcal_sign_in_success"
        const val EVENT_GOOGLE_SIGN_IN_CANCELLED = "gcal_sign_in_cancelled"
        const val EVENT_GOOGLE_SIGN_IN_ERROR = "gcal_sign_in_error"
        const val EVENT_GOOGLE_SIGN_OUT = "gcal_sign_out"
        const val EVENT_PURCHASE_FLOW_STARTED = "purchase_flow_started"
        const val EVENT_PURCHASE_FLOW_ERROR = "purchase_flow_error"

        const val PARAM_SOURCE = "source"
        const val PARAM_ACTION = "action"
        const val PARAM_ENABLED = "enabled"
        const val PARAM_CALENDAR_ID = "calendar_id"
        const val PARAM_ALL_OCCURRENCES = "all_occurrences"
        const val PARAM_MINUTES = "minutes"
        const val PARAM_TRANSPORT_MODE = "transport_mode"
        const val PARAM_HAS_MEETING_URL = "has_meeting_url"
        const val PARAM_PERMISSION_STEP = "permission_step"
        const val PARAM_PLAN_TYPE = "plan_type"
        const val PARAM_ERROR_TYPE = "error_type"

        const val USER_PROP_PLAN_TIER = "plan_tier"
        const val USER_PROP_GOOGLE_CONNECTED = "gcal_connected"
        const val USER_PROP_GLOBAL_ALARM_ENABLED = "global_alarm_enabled"

        const val SOURCE_ACTIVITY = "activity"
        const val SOURCE_NOTIFICATION = "notification"
        const val SOURCE_OPEN_MAP = "OPEN_MAP"
    }
}
