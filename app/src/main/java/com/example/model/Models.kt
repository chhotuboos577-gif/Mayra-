package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class AssistantTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val details: String = "",
    val kind: String = "TASK",
    val priority: String = "NORMAL",
    val completed: Boolean = false,
    val dueLabel: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AutomationRoutine(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val triggerPhrase: String = "",
    val summary: String = "",
    val stepPrompts: List<String> = emptyList(),
    val runCount: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AssistantMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "USER",
    val text: String = "",
    val intentSummary: String? = null,
    val stepSummaries: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class ActionType(val label: String, val isInternalCloudAction: Boolean) {
    CREATE_TASK("Create Task", true),
    SAVE_NOTE("Save Note", true),
    SAVE_ROUTINE("Save Routine", true),
    SET_ALARM("Set Alarm", false),
    SET_TIMER("Start Timer", false),
    CREATE_CALENDAR_EVENT("Schedule Event", false),
    SEND_MESSAGE("Draft Message", false),
    COMPOSE_EMAIL("Compose Email", false),
    DIAL_NUMBER("Open Dialer", false),
    WEB_SEARCH("Web Search", false),
    MAPS_NAVIGATE("Maps Navigation", false),
    OPEN_SETTINGS("Device Settings", false),
    PLAY_MEDIA("Play Media", false);

    companion object {
        fun fromWire(raw: String): ActionType {
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                ?: SAVE_NOTE
        }
    }
}

enum class StepStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED
}

data class AutomationStep(
    val stepId: String,
    val title: String,
    val actionType: ActionType,
    val paramPrimary: String = "",
    val paramSecondary: String = "",
    val paramInt: Int = 0,
    val paramTime: String = "",
    val status: StepStatus = StepStatus.PENDING,
    val statusNote: String = ""
)

data class AiCommandPlan(
    val spokenReply: String,
    val intentSummary: String,
    val steps: List<AutomationStep>
)

enum class VoiceLanguage(val localeTag: String, val displayName: String) {
    HINGLISH("en-IN", "Hinglish (IN)"),
    HINDI("hi-IN", "Hindi"),
    ENGLISH("en-US", "English (US)")
}

enum class OrbPhase(val statusLabel: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("REASONING"),
    EXECUTING("AUTOMATING"),
    SPEAKING("RESPONDING")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
