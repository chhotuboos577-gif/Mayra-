package com.example.viewmodel

import android.util.Log
import com.example.ai.MayraAiService
import com.example.data.MayraRepository
import com.example.model.ActionType
import com.example.model.AssistantMessage
import com.example.model.AssistantTask
import com.example.model.AutomationRoutine
import com.example.model.AutomationStep
import com.example.model.OrbPhase
import com.example.model.StepStatus
import com.example.model.UiState
import com.example.model.VoiceLanguage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException

class MayraViewModel(
    private val repository: MayraRepository,
    private val aiService: MayraAiService,
    private val currentUserId: String
) : ViewModel() {

    val tasksState: StateFlow<UiState<List<AssistantTask>>> = repository.observeTasks(currentUserId)
        .map<List<AssistantTask>, UiState<List<AssistantTask>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing tasks", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load tasks"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val routinesState: StateFlow<UiState<List<AutomationRoutine>>> = repository.observeRoutines(currentUserId)
        .map<List<AutomationRoutine>, UiState<List<AutomationRoutine>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing routines", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load routines"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val messagesState: StateFlow<UiState<List<AssistantMessage>>> = repository.observeMessages(currentUserId)
        .map<List<AssistantMessage>, UiState<List<AssistantMessage>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing messages", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load conversation"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _orbPhase = MutableStateFlow(OrbPhase.IDLE)
    val orbPhase: StateFlow<OrbPhase> = _orbPhase.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(VoiceLanguage.HINGLISH)
    val selectedLanguage: StateFlow<VoiceLanguage> = _selectedLanguage.asStateFlow()

    private val _autoSpeakReplies = MutableStateFlow(true)
    val autoSpeakReplies: StateFlow<Boolean> = _autoSpeakReplies.asStateFlow()

    private val _livePlansByMessageId = MutableStateFlow<Map<String, List<AutomationStep>>>(emptyMap())
    val livePlansByMessageId: StateFlow<Map<String, List<AutomationStep>>> = _livePlansByMessageId.asStateFlow()

    private val _bannerError = MutableStateFlow<String?>(null)
    val bannerError: StateFlow<String?> = _bannerError.asStateFlow()

    private val _actionFeedback = MutableStateFlow<String?>(null)
    val actionFeedback: StateFlow<String?> = _actionFeedback.asStateFlow()

    fun setLanguage(language: VoiceLanguage) {
        _selectedLanguage.value = language
    }

    fun setAutoSpeak(enabled: Boolean) {
        _autoSpeakReplies.value = enabled
    }

    fun updateOrbVoiceState(isListening: Boolean, isSpeaking: Boolean) {
        _orbPhase.value = when {
            isListening -> OrbPhase.LISTENING
            _orbPhase.value == OrbPhase.THINKING -> OrbPhase.THINKING
            _orbPhase.value == OrbPhase.EXECUTING -> OrbPhase.EXECUTING
            isSpeaking -> OrbPhase.SPEAKING
            else -> OrbPhase.IDLE
        }
    }

    fun clearBannerError() {
        _bannerError.value = null
    }

    fun clearActionFeedback() {
        _actionFeedback.value = null
    }

    fun submitCommand(
        rawCommand: String,
        onSpeakReply: (String, VoiceLanguage) -> Unit,
        onExecuteDeviceStep: (AutomationStep) -> Result<String>
    ) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return

        viewModelScope.launch {
            _bannerError.value = null
            _orbPhase.value = OrbPhase.THINKING

            val userMsgResult = repository.addMessage(
                userId = currentUserId,
                role = "USER",
                text = command
            )
            if (userMsgResult.isFailure) {
                _orbPhase.value = OrbPhase.IDLE
                _bannerError.value = userMsgResult.exceptionOrNull()?.localizedMessage
                    ?: "Failed to save message."
                return@launch
            }

            try {
                val recentMessages = (messagesState.value as? UiState.Success)?.data.orEmpty()
                val pendingTasks = (tasksState.value as? UiState.Success)?.data.orEmpty()
                val savedRoutines = (routinesState.value as? UiState.Success)?.data.orEmpty()

                val plan = aiService.planCommand(
                    userCommand = command,
                    preferredLanguage = _selectedLanguage.value,
                    recentMessages = recentMessages,
                    pendingTasks = pendingTasks,
                    savedRoutines = savedRoutines
                )

                _orbPhase.value = if (plan.steps.isNotEmpty()) OrbPhase.EXECUTING else OrbPhase.IDLE

                val stepSummaries = plan.steps.map { "${it.actionType.label}: ${it.title}" }
                val mayraMsgResult = repository.addMessage(
                    userId = currentUserId,
                    role = "MAYRA",
                    text = plan.spokenReply,
                    intentSummary = plan.intentSummary,
                    stepSummaries = stepSummaries
                )

                val messageId = mayraMsgResult.getOrNull()
                if (messageId != null && plan.steps.isNotEmpty()) {
                    _livePlansByMessageId.update { it + (messageId to plan.steps) }
                    executePlannedSteps(
                        messageId = messageId,
                        initialSteps = plan.steps,
                        onExecuteDeviceStep = onExecuteDeviceStep
                    )
                }

                if (_autoSpeakReplies.value) {
                    onSpeakReply(plan.spokenReply, _selectedLanguage.value)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Mayra AI command timed out", e)
                _bannerError.value = "Mayra AI request timed out after 60 seconds. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mayra AI command failed", e)
                _bannerError.value = e.localizedMessage ?: "Mayra AI could not process that command."
            } finally {
                if (_orbPhase.value == OrbPhase.THINKING || _orbPhase.value == OrbPhase.EXECUTING) {
                    _orbPhase.value = OrbPhase.IDLE
                }
            }
        }
    }

    private suspend fun executePlannedSteps(
        messageId: String,
        initialSteps: List<AutomationStep>,
        onExecuteDeviceStep: (AutomationStep) -> Result<String>
    ) {
        val deviceSteps = initialSteps.filter { !it.actionType.isInternalCloudAction }
        val autoLaunchSingleDeviceStep = deviceSteps.size == 1

        for (step in initialSteps) {
            if (step.actionType.isInternalCloudAction) {
                updateStepStatus(messageId, step.stepId, StepStatus.RUNNING, "Syncing to cloud...")
                val result = executeInternalStep(step)
                if (result.isSuccess) {
                    updateStepStatus(
                        messageId,
                        step.stepId,
                        StepStatus.DONE,
                        result.getOrDefault("Saved")
                    )
                } else {
                    updateStepStatus(
                        messageId,
                        step.stepId,
                        StepStatus.FAILED,
                        result.exceptionOrNull()?.localizedMessage ?: "Failed"
                    )
                }
            } else if (autoLaunchSingleDeviceStep) {
                updateStepStatus(messageId, step.stepId, StepStatus.RUNNING, "Launching...")
                val result = onExecuteDeviceStep(step)
                if (result.isSuccess) {
                    updateStepStatus(
                        messageId,
                        step.stepId,
                        StepStatus.DONE,
                        result.getOrDefault("Launched")
                    )
                } else {
                    updateStepStatus(
                        messageId,
                        step.stepId,
                        StepStatus.FAILED,
                        result.exceptionOrNull()?.localizedMessage ?: "Launch failed"
                    )
                }
            } else {
                updateStepStatus(messageId, step.stepId, StepStatus.PENDING, "Ready to launch")
            }
        }
    }

    fun runDeviceStep(
        messageId: String,
        stepId: String,
        onExecuteDeviceStep: (AutomationStep) -> Result<String>
    ) {
        val steps = _livePlansByMessageId.value[messageId] ?: return
        val step = steps.firstOrNull { it.stepId == stepId } ?: return
        if (step.actionType.isInternalCloudAction) {
            viewModelScope.launch {
                updateStepStatus(messageId, stepId, StepStatus.RUNNING, "Syncing...")
                val res = executeInternalStep(step)
                updateStepStatus(
                    messageId,
                    stepId,
                    if (res.isSuccess) StepStatus.DONE else StepStatus.FAILED,
                    res.getOrNull() ?: res.exceptionOrNull()?.localizedMessage ?: "Failed"
                )
            }
        } else {
            val res = onExecuteDeviceStep(step)
            updateStepStatus(
                messageId,
                stepId,
                if (res.isSuccess) StepStatus.DONE else StepStatus.FAILED,
                res.getOrNull() ?: res.exceptionOrNull()?.localizedMessage ?: "Failed"
            )
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage
            }
        }
    }

    private suspend fun executeInternalStep(step: AutomationStep): Result<String> {
        return when (step.actionType) {
            ActionType.CREATE_TASK -> {
                val priority = when (step.paramInt) {
                    3 -> "HIGH"
                    1 -> "LOW"
                    else -> "NORMAL"
                }
                repository.addTask(
                    userId = currentUserId,
                    title = step.paramPrimary.ifBlank { step.title },
                    details = step.paramSecondary,
                    kind = "TASK",
                    priority = priority,
                    dueLabel = step.paramTime.takeIf { it.isNotBlank() }
                ).map { "Task saved to cloud" }
            }

            ActionType.SAVE_NOTE -> {
                repository.addTask(
                    userId = currentUserId,
                    title = step.paramPrimary.ifBlank { step.title },
                    details = step.paramSecondary.ifBlank { step.title },
                    kind = "NOTE",
                    priority = "NORMAL",
                    dueLabel = null
                ).map { "Note saved to memory" }
            }

            ActionType.SAVE_ROUTINE -> {
                val stepList = step.paramTime
                    .split("|")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .ifEmpty {
                        listOf(step.paramSecondary.ifBlank { step.paramPrimary })
                    }
                repository.addRoutine(
                    userId = currentUserId,
                    title = step.paramPrimary.ifBlank { step.title },
                    triggerPhrase = step.paramPrimary.ifBlank { step.title },
                    summary = step.paramSecondary,
                    stepPrompts = stepList
                ).map { "Routine created" }
            }

            else -> Result.success("Ready")
        }
    }

    private fun updateStepStatus(
        messageId: String,
        stepId: String,
        status: StepStatus,
        note: String
    ) {
        _livePlansByMessageId.update { map ->
            val list = map[messageId] ?: return@update map
            val updated = list.map { item ->
                if (item.stepId == stepId) item.copy(status = status, statusNote = note) else item
            }
            map + (messageId to updated)
        }
    }

    fun runRoutine(
        routine: AutomationRoutine,
        onSpeakReply: (String, VoiceLanguage) -> Unit,
        onExecuteDeviceStep: (AutomationStep) -> Result<String>,
        onNavigateToAssistant: () -> Unit
    ) {
        viewModelScope.launch {
            repository.incrementRoutineRunCount(currentUserId, routine.id)
            val combinedPrompt = buildString {
                append("Execute routine '").append(routine.title).append("': ")
                append(routine.stepPrompts.joinToString("; "))
            }
            onNavigateToAssistant()
            submitCommand(
                rawCommand = combinedPrompt,
                onSpeakReply = onSpeakReply,
                onExecuteDeviceStep = onExecuteDeviceStep
            )
        }
    }

    fun addManualTask(title: String, details: String, kind: String, priority: String, dueLabel: String?) {
        viewModelScope.launch {
            val res = repository.addTask(currentUserId, title, details, kind, priority, dueLabel)
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save item"
            }
        }
    }

    fun toggleTaskCompleted(task: AssistantTask) {
        viewModelScope.launch {
            val res = repository.toggleTaskCompleted(currentUserId, task.id, !task.completed)
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update task"
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            val res = repository.deleteTask(currentUserId, taskId)
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete task"
            }
        }
    }

    fun addManualRoutine(title: String, triggerPhrase: String, summary: String, stepsText: String) {
        viewModelScope.launch {
            val steps = stepsText.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(10)
            val res = repository.addRoutine(currentUserId, title, triggerPhrase, summary, steps)
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to create routine"
            }
        }
    }

    fun toggleRoutineActive(routine: AutomationRoutine) {
        viewModelScope.launch {
            val res = repository.toggleRoutineActive(currentUserId, routine.id, !routine.active)
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update routine"
            }
        }
    }

    fun deleteRoutine(routineId: String) {
        viewModelScope.launch {
            val res = repository.deleteRoutine(currentUserId, routineId)
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete routine"
            }
        }
    }

    fun clearConversation() {
        viewModelScope.launch {
            val res = repository.clearMessages(currentUserId)
            _livePlansByMessageId.value = emptyMap()
            _actionFeedback.value = if (res.isSuccess) {
                "Conversation history cleared."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to clear conversation."
            }
        }
    }

    private companion object {
        const val TAG = "MayraVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
