package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.VoiceLockState
import com.example.data.ActionType
import com.example.data.AssistantTask
import com.example.data.ChatMessage
import com.example.data.TaskCategory
import com.example.data.TaskPriority
import com.example.ui.AssistantStatus
import com.example.ui.components.ChatBubble
import com.example.ui.components.EmptyWelcomeCard
import com.example.ui.components.HeroCommandStage
import com.example.ui.components.InlineNoticeBanner
import com.example.ui.components.JarvisMicDialog
import com.example.ui.components.OrbState
import com.example.ui.components.QuickActionStrip
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanArc
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.ObsidianBg
import java.util.Calendar

private data class QuickPromptItem(
    val text: String,
    val icon: ImageVector,
    val accent: Color,
)

@Composable
fun HomeCommandScreen(
    preferredName: String,
    messages: List<ChatMessage>,
    tasks: List<AssistantTask>,
    memoryCount: Int,
    listening: Boolean,
    speaking: Boolean,
    rmsLevel: Float,
    recordingElapsedSec: Float,
    speechDetected: Boolean,
    partialText: String,
    voiceError: String?,
    ttsReady: Boolean,
    ttsStatus: String,
    systemSpeechFallbackEvent: Int,
    voiceLockState: VoiceLockState,
    voiceCaptureLevel: Float,
    assistantStatus: AssistantStatus,
    onSendCommand: (String) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onCancelListening: () -> Unit,
    onCreateSystemSpeechIntent: () -> Intent,
    onSystemSpeechResult: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onSpeakBriefing: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onDispatchAction: (ActionType, String, String, String) -> Unit,
    onDismissAssistantError: () -> Unit,
    onDismissVoiceError: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToSecurity: () -> Unit,
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var micPermissionDenied by remember { mutableStateOf(false) }
    var showMicDialog by remember { mutableStateOf(false) }
    var dialogUnavailableNote by remember { mutableStateOf<String?>(null) }
    var lastHandledFallback by remember { mutableIntStateOf(systemSpeechFallbackEvent) }

    val systemSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                dialogUnavailableNote = null
                onSystemSpeechResult(spoken)
            }
        }
    }

    val launchSystemSpeechDialog = {
        showMicDialog = false
        try {
            dialogUnavailableNote = null
            systemSpeechLauncher.launch(onCreateSystemSpeechIntent())
        } catch (_: Exception) {
            dialogUnavailableNote = "Is device par Google Voice Dialog उपलब्ध nahi hai. HD Mic use karein."
        }
    }

    LaunchedEffect(systemSpeechFallbackEvent) {
        if (systemSpeechFallbackEvent > lastHandledFallback) {
            lastHandledFallback = systemSpeechFallbackEvent
            launchSystemSpeechDialog()
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                micPermissionDenied = false
                showMicDialog = true
                onStartListening()
            } else {
                micPermissionDenied = true
            }
        },
    )

    val triggerMicDialog = {
        when {
            speaking -> onStopSpeaking()
            listening -> {
                showMicDialog = false
                onStopListening()
            }
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> {
                showMicDialog = true
                onStartListening()
            }
            else -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Automatically close dialog when recording finishes or errors out
    LaunchedEffect(listening, voiceError) {
        if (!listening && showMicDialog && (assistantStatus is AssistantStatus.Thinking || voiceError != null)) {
            showMicDialog = false
        }
    }

    val orbState = when {
        voiceLockState.verifying -> OrbState.THINKING
        listening -> OrbState.LISTENING
        assistantStatus is AssistantStatus.Thinking -> OrbState.THINKING
        speaking -> OrbState.SPEAKING
        else -> OrbState.IDLE
    }

    val pendingTasks = remember(tasks) { tasks.filter { !it.completed } }
    val urgentTasks = remember(pendingTasks) {
        pendingTasks.filter { TaskPriority.fromRaw(it.priority) == TaskPriority.HIGH }
    }
    val shoppingTasks = remember(pendingTasks) {
        pendingTasks.filter { TaskCategory.fromRaw(it.category) == TaskCategory.SHOPPING }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size + 1)
        }
    }

    val greeting = remember(preferredName) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 4..11 -> "Suprabhat, $preferredName"
            in 12..16 -> "Namaste, $preferredName"
            in 17..21 -> "Shubh Sandhya, $preferredName"
            else -> "Hello, $preferredName"
        }
    }

    val statusHeadline = when {
        voiceLockState.verifying -> "Verifying Voiceprint…"
        listening && speechDetected -> "Aawaz aa rahi hai — Tap to Send"
        listening -> "Boliye $preferredName, sun raha hoon…"
        assistantStatus is AssistantStatus.Thinking -> "Analyzing Your Voice…"
        speaking -> "Vayu Bol Raha Hai"
        voiceLockState.lastVerified == false -> "Access Denied"
        else -> "Tap Orb to Speak"
    }

    val statusSubtext = when {
        voiceLockState.verifying -> "Checking owner voice signature on-device"
        listening && partialText.isNotBlank() -> "\"$partialText\""
        listening -> "Clear HD Boost ON • Stops automatically after pause"
        assistantStatus is AssistantStatus.Thinking -> "Hindi/Hinglish transcript & action taiyaar ho raha hai"
        speaking -> "Tap orb anytime to interrupt"
        voiceLockState.lastVerified == false -> voiceLockState.statusNote ?: "Voice did not match"
        voiceLockState.enabled -> "Voice Lock ON • Only $preferredName's voice accepted"
        else -> "Crystal-clear HD AI Mic • Hindi, Hinglish & English"
    }

    val statusColor = when {
        voiceLockState.verifying -> AmberGold
        listening -> EmeraldPulse
        assistantStatus is AssistantStatus.Thinking -> AmberGold
        voiceLockState.lastVerified == false -> CrimsonAlert
        else -> CyanArc
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF050A14), Color(0xFF0B152A), ObsidianBg)
                )
            ),
    ) {
        // Bold Command Header
        Surface(
            color = Color(0xFF060C18).copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = when {
                                    voiceLockState.enabled -> "VAYU SECURED • $memoryCount MEM"
                                    else -> "VAYU COMMAND CORE • $memoryCount MEM"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (voiceLockState.enabled) EmeraldPulse else CyanArc,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = onNavigateToSecurity,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (voiceLockState.enabled) EmeraldPulse else AmberGold,
                        ),
                        modifier = Modifier.testTag("voice_lock_shortcut_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = if (voiceLockState.enabled) "Voice Lock active" else "Configure Voice Lock",
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    IconButton(
                        onClick = { if (speaking) onStopSpeaking() else onSpeakBriefing() },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (speaking) AmberGold else CyanArc,
                        ),
                        modifier = Modifier.testTag("briefing_speak_button"),
                    ) {
                        Icon(
                            imageVector = if (speaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (speaking) "Stop speaking" else "Speak daily briefing",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                HorizontalDivider(color = CyanArc.copy(alpha = 0.16f))
            }
        }

        // Scrollable Command Deck & Conversation Feed
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            item(key = "hero_command_stage") {
                HeroCommandStage(
                    orbState = orbState,
                    rmsLevel = if (voiceLockState.verifying) voiceCaptureLevel else rmsLevel,
                    isCompact = messages.isNotEmpty(),
                    recordingElapsedSec = recordingElapsedSec,
                    speechDetected = speechDetected,
                    statusHeadline = statusHeadline,
                    statusSubtext = statusSubtext,
                    statusColor = statusColor,
                    ttsReady = ttsReady,
                    ttsStatus = ttsStatus,
                    onOrbClick = triggerMicDialog,
                    onOpenTtsSettings = onOpenTtsSettings,
                )
            }

            item(key = "quick_action_deck") {
                QuickActionStrip(
                    onYouTube = { onDispatchAction(ActionType.YOUTUBE, "trending hindi songs", "", "Open YouTube") },
                    onCall = { onDispatchAction(ActionType.CALL, "", "", "Open Dialer") },
                    onWhatsApp = { onDispatchAction(ActionType.WHATSAPP, "", "", "Open WhatsApp") },
                    onAlarm = { onDispatchAction(ActionType.ALARM, "07:00", "Morning alarm", "Set Alarm") },
                )
            }

            if (urgentTasks.isNotEmpty() || shoppingTasks.isNotEmpty()) {
                item(key = "briefing_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onNavigateToTasks)
                            .testTag("proactive_briefing_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(AmberGold.copy(alpha = 0.08f), Color.Transparent)
                                    )
                                )
                                .padding(14.dp)
                        ) {
                            if (urgentTasks.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = AmberGold,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "PRIORITY: ${urgentTasks.first().title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = AmberGold,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (urgentTasks.size > 1) {
                                        Text(
                                            text = "+${urgentTasks.size - 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AmberGold,
                                        )
                                    }
                                }
                            }
                            if (urgentTasks.isNotEmpty() && shoppingTasks.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                            }
                            if (shoppingTasks.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.ShoppingBag,
                                        contentDescription = null,
                                        tint = CyanArc,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Aapko yeh lena hai: ${shoppingTasks.take(2).joinToString(", ") { it.title }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (messages.isEmpty()) {
                item(key = "welcome_hint") {
                    EmptyWelcomeCard(preferredName = preferredName)
                }
            }

            items(messages, key = { it.id.ifBlank { it.text.hashCode().toString() } }) { msg ->
                ChatBubble(
                    message = msg,
                    onSpeak = { onSpeakText(msg.text) },
                    onDispatchAction = onDispatchAction,
                )
            }

            if (assistantStatus is AssistantStatus.Thinking) {
                item(key = "thinking_bubble") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.42f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = AmberGold,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Vayu aapki aawaz samajh raha hai…",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberGold,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        // Actionable Notices
        AnimatedVisibility(visible = micPermissionDenied) {
            InlineNoticeBanner(
                text = "Microphone permission allow karein taaki Vayu aapki clear aawaz sun sake.",
                color = AmberGold,
                onDismiss = { micPermissionDenied = false },
            )
        }

        AnimatedVisibility(visible = dialogUnavailableNote != null) {
            InlineNoticeBanner(
                text = dialogUnavailableNote.orEmpty(),
                color = AmberGold,
                onDismiss = { dialogUnavailableNote = null },
            )
        }

        AnimatedVisibility(visible = voiceError != null) {
            InlineNoticeBanner(
                text = voiceError.orEmpty(),
                color = AmberGold,
                actionLabel = if (voiceError?.contains("Volume", true) == true || voiceError?.contains("TTS", true) == true) {
                    "Settings"
                } else {
                    "Mic Dialog"
                },
                onAction = {
                    if (voiceError?.contains("Volume", true) == true || voiceError?.contains("TTS", true) == true) {
                        onOpenTtsSettings()
                    } else {
                        onDismissVoiceError()
                        launchSystemSpeechDialog()
                    }
                },
                onDismiss = onDismissVoiceError,
            )
        }

        AnimatedVisibility(visible = assistantStatus is AssistantStatus.Error) {
            val msg = (assistantStatus as? AssistantStatus.Error)?.message.orEmpty()
            InlineNoticeBanner(
                text = msg,
                color = MaterialTheme.colorScheme.error,
                onDismiss = onDismissAssistantError,
            )
        }

        // Bold Quick Command Chips
        val quickChips = remember {
            listOf(
                QuickPromptItem("Aaj ka urgent kaam kya hai?", Icons.Default.TaskAlt, AmberGold),
                QuickPromptItem("YouTube pe lo-fi hindi songs chalao", Icons.Default.PlayArrow, Color(0xFFFF4D6D)),
                QuickPromptItem("Yaad rakhna doodh aur bread lena hai", Icons.Default.ShoppingBag, EmeraldPulse),
                QuickPromptItem("Mujhe kya lena hai?", Icons.Default.ShoppingBag, CyanArc),
                QuickPromptItem("Subah 7 baje alarm lagao", Icons.Default.Alarm, AmberGold),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickChips.forEach { chip ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, chip.accent.copy(alpha = 0.28f)),
                    modifier = Modifier.clickable { onSendCommand(chip.text) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = chip.icon,
                            contentDescription = null,
                            tint = chip.accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = chip.text,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Bold Dual-Action Floating Command Dock
        Surface(
            color = Color(0xFF0A1426),
            tonalElevation = 4.dp,
            border = BorderStroke(
                width = 1.2.dp,
                color = when {
                    listening -> EmeraldPulse
                    speaking -> CyanArc.copy(alpha = 0.65f)
                    else -> CyanArc.copy(alpha = 0.28f)
                },
            ),
            shape = RoundedCornerShape(30.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp, top = 2.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = triggerMicDialog,
                    modifier = Modifier.testTag("system_voice_dialog_button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = "Open HD Mic Dialog",
                        tint = if (listening) EmeraldPulse else CyanArc,
                        modifier = Modifier.size(21.dp),
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = "Boliye ya likhiye, $preferredName…",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotBlank()) {
                                onSendCommand(inputText)
                                inputText = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_input_field"),
                )

                if (inputText.isNotBlank()) {
                    FilledIconButton(
                        onClick = {
                            onSendCommand(inputText)
                            inputText = ""
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = CyanArc,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_command_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send command",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    FilledIconButton(
                        onClick = triggerMicDialog,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (listening) EmeraldPulse else CyanArc,
                            contentColor = Color(0xFF04131B),
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mic_command_button"),
                    ) {
                        Icon(
                            imageVector = if (listening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = if (listening) "Stop and send voice" else "Open HD Mic Dialog",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }

    if (showMicDialog) {
        JarvisMicDialog(
            preferredName = preferredName,
            listening = listening,
            rmsLevel = rmsLevel,
            elapsedSec = recordingElapsedSec,
            speechDetected = speechDetected,
            onStopAndSend = {
                showMicDialog = false
                onStopListening()
            },
            onUseSystemDialog = launchSystemSpeechDialog,
            onDismiss = {
                showMicDialog = false
                onCancelListening()
            },
        )
    }
}
