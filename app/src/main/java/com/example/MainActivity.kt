package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.VayuAiService
import com.example.core.VoiceEngine
import com.example.core.VoiceLockEngine
import com.example.core.authStateFlow
import com.example.core.configureAppCheck
import com.example.core.signOut
import com.example.data.UserProfile
import com.example.data.VayuRepository
import com.example.ui.DataUiState
import com.example.ui.VayuViewModel
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeCommandScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.CyanArc
import com.example.ui.theme.VayuTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class VayuTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    HOME("Vayu", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "tab_vayu"),
    TASKS("Tasks", Icons.Filled.CheckCircle, Icons.Outlined.CheckCircle, "tab_tasks"),
    MEMORY("Memory", Icons.Filled.Psychology, Icons.Outlined.Psychology, "tab_memory"),
    ACTIONS("Actions", Icons.Filled.Bolt, Icons.Outlined.Bolt, "tab_actions"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            VayuTheme {
                VayuAppRoot()
            }
        }
    }
}

@Composable
private fun VayuAppRoot() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { /* authStateFlow updates reactively */ })
    } else {
        key(user.uid) {
            VayuAuthenticatedShell(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
            )
        }
    }
}

@Composable
private fun VayuAuthenticatedShell(
    currentUserId: String,
    userEmail: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: VayuViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VayuViewModel(
                    repository = VayuRepository(db),
                    aiService = VayuAiService(),
                    voiceEngine = VoiceEngine(app.applicationContext),
                    voiceLockEngine = VoiceLockEngine(app.applicationContext),
                    appContext = app.applicationContext,
                    currentUserId = currentUserId,
                )
            }
        },
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val contactsState by viewModel.contactsState.collectAsStateWithLifecycle()

    val listening by viewModel.listening.collectAsStateWithLifecycle()
    val speaking by viewModel.speaking.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val recordingElapsedSec by viewModel.recordingElapsedSec.collectAsStateWithLifecycle()
    val speechDetected by viewModel.speechDetected.collectAsStateWithLifecycle()
    val lastMicInfo by viewModel.lastMicInfo.collectAsStateWithLifecycle()
    val micBoost by viewModel.micBoost.collectAsStateWithLifecycle()
    val partialText by viewModel.partialText.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val voiceSettings by viewModel.voiceSettings.collectAsStateWithLifecycle()
    val ttsReady by viewModel.ttsReady.collectAsStateWithLifecycle()
    val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
    val systemSpeechFallbackEvent by viewModel.systemSpeechFallbackEvent.collectAsStateWithLifecycle()
    val voiceLockState by viewModel.voiceLockState.collectAsStateWithLifecycle()
    val voiceCaptureLevel by viewModel.voiceCaptureLevel.collectAsStateWithLifecycle()
    val assistantStatus by viewModel.assistantStatus.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val draftState by viewModel.draftState.collectAsStateWithLifecycle()

    val profile = (profileState as? DataUiState.Success)?.data ?: UserProfile(userId = currentUserId)
    val tasks = (tasksState as? DataUiState.Success)?.data.orEmpty()
    val memories = (memoriesState as? DataUiState.Success)?.data.orEmpty()
    val messages = (messagesState as? DataUiState.Success)?.data.orEmpty()
    val contacts = (contactsState as? DataUiState.Success)?.data.orEmpty()

    var selectedTab by remember { mutableStateOf(VayuTab.HOME) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissBanner()
    }

    // Surface Firestore stream errors transparently via snackbar
    val streamError = listOf(profileState, tasksState, memoriesState, messagesState, contactsState)
        .filterIsInstance<DataUiState.Error>()
        .firstOrNull()?.message

    LaunchedEffect(streamError) {
        val err = streamError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
    }

    if (selectedTab != VayuTab.HOME) {
        BackHandler { selectedTab = VayuTab.HOME }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useRail) {
                    androidx.compose.foundation.layout.Column {
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            VayuTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = CyanArc,
                                        selectedTextColor = CyanArc,
                                        indicatorColor = CyanArc.copy(alpha = 0.16f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(tab.tag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        VayuTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (selectedTab) {
                        VayuTab.HOME -> HomeCommandScreen(
                            preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                            messages = messages,
                            tasks = tasks,
                            memoryCount = memories.size,
                            listening = listening,
                            speaking = speaking,
                            rmsLevel = rmsLevel,
                            recordingElapsedSec = recordingElapsedSec,
                            speechDetected = speechDetected,
                            partialText = partialText,
                            voiceError = voiceError,
                            ttsReady = ttsReady,
                            ttsStatus = ttsStatus,
                            systemSpeechFallbackEvent = systemSpeechFallbackEvent,
                            voiceLockState = voiceLockState,
                            voiceCaptureLevel = voiceCaptureLevel,
                            assistantStatus = assistantStatus,
                            onSendCommand = { viewModel.sendCommand(it, fromVoice = false) },
                            onStartListening = { viewModel.startVoiceListening() },
                            onStopListening = { viewModel.stopVoiceListening() },
                            onCancelListening = { viewModel.cancelVoiceListening() },
                            onCreateSystemSpeechIntent = { viewModel.createSystemSpeechIntent() },
                            onSystemSpeechResult = { viewModel.onSystemSpeechResult(it) },
                            onSpeakText = { viewModel.speakText(it) },
                            onStopSpeaking = { viewModel.stopSpeaking() },
                            onSpeakBriefing = { viewModel.speakDailyBriefing() },
                            onOpenTtsSettings = { viewModel.openTtsSettings(context) },
                            onDispatchAction = viewModel::dispatchAction,
                            onDismissAssistantError = { viewModel.dismissAssistantError() },
                            onDismissVoiceError = { viewModel.dismissVoiceError() },
                            onNavigateToTasks = { selectedTab = VayuTab.TASKS },
                            onNavigateToSecurity = { selectedTab = VayuTab.ACTIONS },
                        )

                        VayuTab.TASKS -> TasksScreen(
                            preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                            tasks = tasks,
                            onAddTask = viewModel::addTask,
                            onToggleComplete = viewModel::toggleTaskCompleted,
                            onCyclePriority = viewModel::cycleTaskPriority,
                            onDeleteTask = viewModel::deleteTask,
                            onExportCalendar = viewModel::dispatchAction,
                        )

                        VayuTab.MEMORY -> MemoryScreen(
                            preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                            memories = memories,
                            onAddMemory = viewModel::addMemory,
                            onTogglePin = viewModel::toggleMemoryPinned,
                            onDeleteMemory = viewModel::deleteMemory,
                        )

                        VayuTab.ACTIONS -> ActionsScreen(
                            profile = profile,
                            userEmail = userEmail,
                            contacts = contacts,
                            draftState = draftState,
                            voiceSettings = voiceSettings,
                            ttsReady = ttsReady,
                            ttsStatus = ttsStatus,
                            lastMicInfo = lastMicInfo,
                            micBoost = micBoost,
                            voiceLockState = voiceLockState,
                            voiceCaptureLevel = voiceCaptureLevel,
                            messageCount = messages.size,
                            memoryCount = memories.size,
                            onUpdateDraftChannel = viewModel::updateDraftChannel,
                            onUpdateDraftTone = viewModel::updateDraftTone,
                            onUpdateDraftIncoming = viewModel::updateDraftIncoming,
                            onUpdateDraftOutput = viewModel::updateDraftOutput,
                            onGenerateReply = viewModel::generateSmartReply,
                            onDispatchAction = viewModel::dispatchAction,
                            onAddContact = viewModel::addContact,
                            onDeleteContact = viewModel::deleteContact,
                            onUpdateSettings = viewModel::updateSettings,
                            onSelectVoiceStyle = viewModel::selectVoiceStyle,
                            onUpdateVoicePitch = viewModel::updateVoicePitch,
                            onUpdateVoiceRate = viewModel::updateVoiceRate,
                            onMicBoostChange = viewModel::setMicBoost,
                            onTestJarvisVoice = viewModel::testJarvisVoice,
                            onTestMic = {
                                selectedTab = VayuTab.HOME
                                viewModel.testMicListening()
                            },
                            onPlayLastMic = viewModel::playLastMicRecording,
                            onReconnectTts = viewModel::reinitializeTts,
                            onOpenTtsSettings = { viewModel.openTtsSettings(context) },
                            onToggleVoiceLock = viewModel::toggleVoiceLock,
                            onSelectVoiceStrictness = viewModel::setVoiceLockStrictness,
                            onSelectVoiceSessionWindow = viewModel::setVoiceLockSessionWindow,
                            onRecordVoiceSample = viewModel::recordVoiceEnrollmentSample,
                            onResetVoiceEnrollment = viewModel::resetVoiceEnrollment,
                            onLockVoiceNow = viewModel::lockVoiceSessionNow,
                            onClearVoiceprint = viewModel::clearVoiceprint,
                            onClearChat = viewModel::clearChatHistory,
                            onClearMemories = viewModel::clearAllMemories,
                            onSignOut = {
                                signOut(credentialManager = credentialManager, scope = scope)
                            },
                        )
                    }
                }
            }
        }
    }
}
