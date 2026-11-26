package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.MayraAiService
import com.example.automation.DeviceAutomationExecutor
import com.example.data.MayraRepository
import com.example.firebase.configureAppCheck
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.RoutinesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.MayraAiTheme
import com.example.ui.theme.ObsidianPanel
import com.example.ui.theme.ObsidianVoid
import com.example.viewmodel.MayraViewModel
import com.example.voice.VoiceEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class MayraTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    ASSISTANT("Mayra", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    ROUTINES("Routines", Icons.Rounded.AutoMode, Icons.Outlined.AutoMode),
    TASKS("Tasks", Icons.Rounded.TaskAlt, Icons.Outlined.TaskAlt),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            MayraAiTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            MayraMainWorkspace(currentUserId = user.uid)
        }
    }
}

@Composable
private fun MayraMainWorkspace(currentUserId: String) {
    val context = LocalContext.current
    val viewModel: MayraViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MayraViewModel(
                    repository = MayraRepository(db),
                    aiService = MayraAiService(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val voiceEngine = remember(context) { VoiceEngine(context.applicationContext) }
    val deviceExecutor = remember(context) { DeviceAutomationExecutor(context.applicationContext) }

    DisposableEffect(voiceEngine) {
        onDispose { voiceEngine.release() }
    }

    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val routinesState by viewModel.routinesState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val orbPhase by viewModel.orbPhase.collectAsStateWithLifecycle()
    val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
    val autoSpeakReplies by viewModel.autoSpeakReplies.collectAsStateWithLifecycle()
    val livePlansByMessageId by viewModel.livePlansByMessageId.collectAsStateWithLifecycle()
    val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()
    val actionFeedback by viewModel.actionFeedback.collectAsStateWithLifecycle()

    val isListening by voiceEngine.isListening.collectAsStateWithLifecycle()
    val isSpeaking by voiceEngine.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by voiceEngine.partialTranscript.collectAsStateWithLifecycle()
    val rmsLevel by voiceEngine.rmsLevel.collectAsStateWithLifecycle()
    val voiceError by voiceEngine.voiceError.collectAsStateWithLifecycle()

    LaunchedEffect(isListening, isSpeaking) {
        viewModel.updateOrbVoiceState(isListening = isListening, isSpeaking = isSpeaking)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionFeedback) {
        val msg = actionFeedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearActionFeedback()
    }

    var selectedTab by rememberSaveable { mutableStateOf(MayraTab.ASSISTANT) }

    BackHandler(enabled = selectedTab != MayraTab.ASSISTANT) {
        selectedTab = MayraTab.ASSISTANT
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = ObsidianPanel
                    ) {
                        MayraTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("nav_tab_${tab.name}"),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = JarvisCyan,
                                    selectedTextColor = JarvisCyan,
                                    indicatorColor = JarvisCyan.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = ObsidianPanel
                    ) {
                        MayraTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("rail_tab_${tab.name}"),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = JarvisCyan,
                                    selectedTextColor = JarvisCyan,
                                    indicatorColor = JarvisCyan.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }

                when (selectedTab) {
                    MayraTab.ASSISTANT -> {
                        AssistantScreen(
                            messagesState = messagesState,
                            orbPhase = orbPhase,
                            rmsLevel = rmsLevel,
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            partialTranscript = partialTranscript,
                            selectedLanguage = selectedLanguage,
                            livePlansByMessageId = livePlansByMessageId,
                            bannerError = bannerError,
                            voiceError = voiceError,
                            onLanguageSelected = viewModel::setLanguage,
                            onStartListening = {
                                voiceEngine.startListening(selectedLanguage) { finalText ->
                                    viewModel.submitCommand(
                                        rawCommand = finalText,
                                        onSpeakReply = { reply, lang -> voiceEngine.speak(reply, lang) },
                                        onExecuteDeviceStep = { step -> deviceExecutor.executeDeviceStep(step) }
                                    )
                                }
                            },
                            onStopListening = { voiceEngine.stopListening() },
                            onStopSpeaking = { voiceEngine.stopSpeaking() },
                            onSendCommand = { cmd ->
                                viewModel.submitCommand(
                                    rawCommand = cmd,
                                    onSpeakReply = { reply, lang -> voiceEngine.speak(reply, lang) },
                                    onExecuteDeviceStep = { step -> deviceExecutor.executeDeviceStep(step) }
                                )
                            },
                            onRunStep = { messageId, stepId ->
                                viewModel.runDeviceStep(
                                    messageId = messageId,
                                    stepId = stepId,
                                    onExecuteDeviceStep = { step -> deviceExecutor.executeDeviceStep(step) }
                                )
                            },
                            onDismissError = {
                                viewModel.clearBannerError()
                                voiceEngine.clearError()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    MayraTab.ROUTINES -> {
                        RoutinesScreen(
                            routinesState = routinesState,
                            onRunRoutine = { routine ->
                                viewModel.runRoutine(
                                    routine = routine,
                                    onSpeakReply = { reply, lang -> voiceEngine.speak(reply, lang) },
                                    onExecuteDeviceStep = { step -> deviceExecutor.executeDeviceStep(step) },
                                    onNavigateToAssistant = { selectedTab = MayraTab.ASSISTANT }
                                )
                            },
                            onCreateRoutine = viewModel::addManualRoutine,
                            onToggleActive = viewModel::toggleRoutineActive,
                            onDeleteRoutine = viewModel::deleteRoutine,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    MayraTab.TASKS -> {
                        TasksScreen(
                            tasksState = tasksState,
                            onToggleCompleted = viewModel::toggleTaskCompleted,
                            onDeleteTask = viewModel::deleteTask,
                            onAddTask = viewModel::addManualTask,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    MayraTab.SETTINGS -> {
                        SettingsScreen(
                            selectedLanguage = selectedLanguage,
                            autoSpeakReplies = autoSpeakReplies,
                            onLanguageSelected = viewModel::setLanguage,
                            onAutoSpeakChanged = viewModel::setAutoSpeak,
                            onClearConversation = viewModel::clearConversation,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
