package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ActionDispatcher
import com.example.core.JarvisVoiceStyle
import com.example.core.VoiceLockState
import com.example.core.VoiceLockStrictness
import com.example.core.VoiceSettings
import com.example.data.ActionType
import com.example.data.LanguageMode
import com.example.data.TrustedContact
import com.example.data.UserProfile
import com.example.ui.DraftUiState
import com.example.ui.components.VoiceEnrollSheet
import com.example.ui.components.VoiceLockSecurityCard
import com.example.ui.components.VoiceStudioCard
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanArc
import com.example.ui.theme.EmeraldPulse

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsScreen(
    profile: UserProfile,
    userEmail: String,
    contacts: List<TrustedContact>,
    draftState: DraftUiState,
    voiceSettings: VoiceSettings,
    ttsReady: Boolean,
    ttsStatus: String,
    lastMicInfo: String,
    micBoost: Float,
    voiceLockState: VoiceLockState,
    voiceCaptureLevel: Float,
    messageCount: Int,
    memoryCount: Int,
    onUpdateDraftChannel: (String) -> Unit,
    onUpdateDraftTone: (String) -> Unit,
    onUpdateDraftIncoming: (String) -> Unit,
    onUpdateDraftOutput: (String) -> Unit,
    onGenerateReply: () -> Unit,
    onDispatchAction: (ActionType, String, String, String) -> Unit,
    onAddContact: (String, String, String, String) -> Unit,
    onDeleteContact: (String) -> Unit,
    onUpdateSettings: (String, LanguageMode, Boolean, Boolean) -> Unit,
    onSelectVoiceStyle: (JarvisVoiceStyle) -> Unit,
    onUpdateVoicePitch: (Float) -> Unit,
    onUpdateVoiceRate: (Float) -> Unit,
    onMicBoostChange: (Float) -> Unit,
    onTestJarvisVoice: () -> Unit,
    onTestMic: () -> Unit,
    onPlayLastMic: () -> Unit,
    onReconnectTts: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onToggleVoiceLock: (Boolean) -> Unit,
    onSelectVoiceStrictness: (VoiceLockStrictness) -> Unit,
    onSelectVoiceSessionWindow: (Int) -> Unit,
    onRecordVoiceSample: () -> Unit,
    onResetVoiceEnrollment: () -> Unit,
    onLockVoiceNow: () -> Unit,
    onClearVoiceprint: () -> Unit,
    onClearChat: () -> Unit,
    onClearMemories: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    var showAddContact by remember { mutableStateOf(false) }
    var showEnrollSheet by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    var showClearMemoryDialog by remember { mutableStateOf(false) }
    var preferredNameInput by remember(profile.preferredName) { mutableStateOf(profile.preferredName) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header") {
            Column {
                Text(
                    text = "VOICE, COMMS & PRIVACY",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldPulse,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Command Studio & Hub",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Jarvis Strong Voice Studio
        item(key = "jarvis_voice_studio") {
            VoiceStudioCard(
                preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                voiceSettings = voiceSettings,
                ttsReady = ttsReady,
                ttsStatus = ttsStatus,
                lastMicInfo = lastMicInfo,
                micBoost = micBoost,
                onSelectStyle = onSelectVoiceStyle,
                onPitchChange = onUpdateVoicePitch,
                onRateChange = onUpdateVoiceRate,
                onMicBoostChange = onMicBoostChange,
                onTestVoice = onTestJarvisVoice,
                onTestMic = onTestMic,
                onPlayLastMic = onPlayLastMic,
                onReconnectTts = onReconnectTts,
                onOpenTtsSettings = onOpenTtsSettings,
            )
        }

        // Owner Voice Lock Security
        item(key = "voice_lock_security") {
            VoiceLockSecurityCard(
                preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                voiceLockState = voiceLockState,
                onToggleEnabled = onToggleVoiceLock,
                onSelectStrictness = onSelectVoiceStrictness,
                onSelectSessionWindow = onSelectVoiceSessionWindow,
                onOpenEnroll = {
                    onResetVoiceEnrollment()
                    showEnrollSheet = true
                },
                onLockNow = onLockVoiceNow,
                onClearVoiceprint = onClearVoiceprint,
            )
        }

        // Smart Reply Composer
        item(key = "smart_reply") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, CyanArc.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CyanArc.copy(alpha = 0.14f),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = CyanArc,
                                modifier = Modifier.padding(9.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Smart Email / Message Reply", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Paste karein — Vayu aapke tone mein reply draft kar dega",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("WhatsApp", "Email", "SMS").forEach { ch ->
                            FilterChip(
                                selected = draftState.channel == ch,
                                onClick = { onUpdateDraftChannel(ch) },
                                label = { Text(ch) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Polite", "Friendly", "Professional", "Short").forEach { t ->
                            FilterChip(
                                selected = draftState.tone == t,
                                onClick = { onUpdateDraftTone(t) },
                                label = { Text(t) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draftState.incoming,
                        onValueChange = onUpdateDraftIncoming,
                        label = { Text("Incoming mail / message") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("incoming_message_input"),
                    )

                    Button(
                        onClick = onGenerateReply,
                        enabled = draftState.incoming.isNotBlank() && !draftState.generating,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanArc, contentColor = MaterialTheme.colorScheme.onPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("generate_reply_button"),
                    ) {
                        if (draftState.generating) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Drafting…")
                        } else {
                            Text("Generate Reply", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (draftState.error != null) {
                        Text(
                            text = draftState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonAlert,
                        )
                    }

                    if (draftState.draft.isNotBlank()) {
                        OutlinedTextField(
                            value = draftState.draft,
                            onValueChange = onUpdateDraftOutput,
                            label = { Text("Vayu ka Draft (edit kar sakte hain)") },
                            minLines = 2,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val action = when (draftState.channel) {
                                        "Email" -> ActionType.EMAIL
                                        "SMS" -> ActionType.SMS
                                        else -> ActionType.WHATSAPP
                                    }
                                    onDispatchAction(action, "", draftState.draft, "Reply from ${profile.preferredName}")
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Send via ${draftState.channel}")
                            }
                            IconButton(onClick = { ActionDispatcher.shareText(context, draftState.draft) }) {
                                Icon(Icons.Default.Share, contentDescription = "Share reply", tint = CyanArc)
                            }
                        }
                    }
                }
            }
        }

        // Quick Contacts
        item(key = "contacts_section") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Trusted Contacts", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Voice se call/WhatsApp karne ke liye save karein.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalButton(onClick = { showAddContact = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    if (contacts.isEmpty()) {
                        Text(
                            text = "Abhi koi contact save nahi hai.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        contacts.forEach { contact ->
                            ContactRow(
                                contact = contact,
                                onCall = { onDispatchAction(ActionType.CALL, contact.phone, "", "Call ${contact.name}") },
                                onWhatsApp = { onDispatchAction(ActionType.WHATSAPP, contact.phone, "Namaste ${contact.name}!", "WhatsApp ${contact.name}") },
                                onSms = { onDispatchAction(ActionType.SMS, contact.phone, "", "SMS ${contact.name}") },
                                onEmail = { onDispatchAction(ActionType.EMAIL, contact.email, "", "Email ${contact.name}") },
                                onDelete = { onDeleteContact(contact.id) },
                            )
                        }
                    }
                }
            }
        }

        // Voice & Language Preferences
        item(key = "preferences") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Voice & Personality", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = preferredNameInput,
                            onValueChange = { preferredNameInput = it },
                            label = { Text("Aapko kya bulayein?") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                onUpdateSettings(
                                    preferredNameInput,
                                    LanguageMode.fromRaw(profile.languageMode),
                                    profile.autoSpeak,
                                    profile.voiceEnabled,
                                )
                            },
                            modifier = Modifier.height(52.dp),
                        ) {
                            Text("Save")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val currentMode = LanguageMode.fromRaw(profile.languageMode)
                        LanguageMode.entries.forEach { mode ->
                            FilterChip(
                                selected = currentMode == mode,
                                onClick = {
                                    onUpdateSettings(
                                        profile.preferredName,
                                        mode,
                                        profile.autoSpeak,
                                        profile.voiceEnabled,
                                    )
                                },
                                label = { Text(mode.label) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Speak Replies", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Vayu har jawab natural voice mein bolkar sunayega.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = profile.autoSpeak,
                            onCheckedChange = { checked ->
                                onUpdateSettings(
                                    profile.preferredName,
                                    LanguageMode.fromRaw(profile.languageMode),
                                    checked,
                                    profile.voiceEnabled,
                                )
                            },
                        )
                    }
                }
            }
        }

        // Privacy & Security Vault
        item(key = "privacy_vault") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, EmeraldPulse.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldPulse.copy(alpha = 0.14f),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = EmeraldPulse,
                                modifier = Modifier.padding(9.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Privacy & Security Vault", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = userEmail.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = "Private storage: $memoryCount memories • $messageCount chat messages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Data sirf aapke Google account UID se locked hai. Kisi aur ko access nahi mil sakta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldPulse,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showClearChatDialog = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Clear Chat")
                        }
                        OutlinedButton(
                            onClick = { showClearMemoryDialog = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Clear Memories")
                        }
                    }
                    Button(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = CrimsonAlert,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }

    if (showEnrollSheet) {
        VoiceEnrollSheet(
            preferredName = profile.preferredName.ifBlank { "Karan Sir" },
            voiceLockState = voiceLockState,
            captureLevel = voiceCaptureLevel,
            onRecordSample = onRecordVoiceSample,
            onResetEnrollment = onResetVoiceEnrollment,
            onDismiss = { showEnrollSheet = false },
        )
    }

    if (showAddContact) {
        AddContactSheet(
            onDismiss = { showAddContact = false },
            onSave = { name, rel, phone, email ->
                onAddContact(name, rel, phone, email)
                showAddContact = false
            },
        )
    }

    if (showClearChatDialog) {
        AlertDialog(
            onDismissRequest = { showClearChatDialog = false },
            title = { Text("Clear Chat History?") },
            text = { Text("Saare chat messages permanently delete ho jayenge. Memories safe rahengi.") },
            confirmButton = {
                TextButton(onClick = { onClearChat(); showClearChatDialog = false }) {
                    Text("Delete", color = CrimsonAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showClearMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearMemoryDialog = false },
            title = { Text("Clear All Memories?") },
            text = { Text("Vayu aapki saari saved memories aur habits bhool jayega.") },
            confirmButton = {
                TextButton(onClick = { onClearMemories(); showClearMemoryDialog = false }) {
                    Text("Delete", color = CrimsonAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearMemoryDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ContactRow(
    contact: TrustedContact,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onSms: () -> Unit,
    onEmail: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(contact.name, style = MaterialTheme.typography.titleSmall)
                    val subtitle = listOf(contact.relation, contact.phone, contact.email)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete contact", modifier = Modifier.size(18.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (contact.phone.isNotBlank()) {
                    IconButton(onClick = onCall) {
                        Icon(Icons.Default.Call, contentDescription = "Call ${contact.name}", tint = EmeraldPulse, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onWhatsApp) {
                        Icon(Icons.Default.Chat, contentDescription = "WhatsApp ${contact.name}", tint = CyanArc, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onSms) {
                        Icon(Icons.Default.Sms, contentDescription = "SMS ${contact.name}", tint = AmberGold, modifier = Modifier.size(20.dp))
                    }
                }
                if (contact.email.isNotBlank()) {
                    IconButton(onClick = onEmail) {
                        Icon(Icons.Default.Email, contentDescription = "Email ${contact.name}", tint = CyanArc, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddContactSheet(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Add Trusted Contact", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = relation, onValueChange = { relation = it }, label = { Text("Relation (e.g. Mom, Boss)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone (+91...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { if (name.isNotBlank()) onSave(name, relation, phone, email) },
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CyanArc, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Text("Save Contact", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
