package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.JarvisVoiceStyle
import com.example.core.VoiceLockState
import com.example.core.VoiceLockStrictness
import com.example.core.VoiceSettings
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanArc
import com.example.ui.theme.EmeraldPulse
import kotlin.math.roundToInt

@Composable
fun VoiceStudioCard(
    preferredName: String,
    voiceSettings: VoiceSettings,
    ttsReady: Boolean,
    ttsStatus: String,
    lastMicInfo: String,
    micBoost: Float,
    onSelectStyle: (JarvisVoiceStyle) -> Unit,
    onPitchChange: (Float) -> Unit,
    onRateChange: (Float) -> Unit,
    onMicBoostChange: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onTestMic: () -> Unit,
    onPlayLastMic: () -> Unit,
    onReconnectTts: () -> Unit,
    onOpenTtsSettings: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, CyanArc.copy(alpha = 0.32f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CyanArc.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = null,
                        tint = CyanArc,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Jarvis Strong Voice Studio", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Deep, commanding Hindi voice profile",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live TTS Diagnostic Status Pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = (if (ttsReady) EmeraldPulse else AmberGold).copy(alpha = 0.12f),
                border = BorderStroke(1.dp, (if (ttsReady) EmeraldPulse else AmberGold).copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (ttsReady) EmeraldPulse else AmberGold),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = ttsStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ttsReady) EmeraldPulse else AmberGold,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.TextButton(
                        onClick = if (ttsReady) onOpenTtsSettings else onReconnectTts,
                        modifier = Modifier.testTag("tts_action_link"),
                    ) {
                        Text(
                            text = if (ttsReady) "Settings" else "Retry",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = CyanArc,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                JarvisVoiceStyle.entries.forEach { style ->
                    FilterChip(
                        selected = voiceSettings.style == style,
                        onClick = { onSelectStyle(style) },
                        label = { Text(style.label) },
                        modifier = Modifier.testTag("voice_style_${style.name.lowercase()}"),
                    )
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Voice Depth (Pitch)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${(voiceSettings.pitch * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanArc,
                    )
                }
                Slider(
                    value = voiceSettings.pitch,
                    onValueChange = onPitchChange,
                    valueRange = 0.70f..1.25f,
                    colors = SliderDefaults.colors(thumbColor = CyanArc, activeTrackColor = CyanArc),
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Speech Cadence (Speed)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${(voiceSettings.rate * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberGold,
                    )
                }
                Slider(
                    value = voiceSettings.rate,
                    onValueChange = onRateChange,
                    valueRange = 0.75f..1.20f,
                    colors = SliderDefaults.colors(thumbColor = AmberGold, activeTrackColor = AmberGold),
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Mic Sensitivity Boost", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${(micBoost * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPulse,
                    )
                }
                Slider(
                    value = micBoost,
                    onValueChange = onMicBoostChange,
                    valueRange = 1.0f..3.0f,
                    colors = SliderDefaults.colors(thumbColor = EmeraldPulse, activeTrackColor = EmeraldPulse),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onTestVoice,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("test_jarvis_voice_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Voice")
                }
                OutlinedButton(
                    onClick = onTestMic,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("test_mic_button"),
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp), tint = EmeraldPulse)
                    Spacer(Modifier.width(6.dp))
                    Text("Test Mic")
                }
            }

            OutlinedButton(
                onClick = onPlayLastMic,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("play_last_mic_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanArc)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Play My Last Mic Audio • $lastMicInfo",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onReconnectTts,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("Reconnect Engine", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onOpenTtsSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("TTS Settings", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun VoiceLockSecurityCard(
    preferredName: String,
    voiceLockState: VoiceLockState,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectStrictness: (VoiceLockStrictness) -> Unit,
    onSelectSessionWindow: (Int) -> Unit,
    onOpenEnroll: () -> Unit,
    onLockNow: () -> Unit,
    onClearVoiceprint: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (voiceLockState.enabled) EmeraldPulse.copy(alpha = 0.45f) else AmberGold.copy(alpha = 0.35f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            (if (voiceLockState.enabled) EmeraldPulse else AmberGold).copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (voiceLockState.enabled) Icons.Default.Shield else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (voiceLockState.enabled) EmeraldPulse else AmberGold,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Owner Voice Lock", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = when {
                            voiceLockState.enabled -> "Sirf $preferredName ki aawaz accept hogi"
                            voiceLockState.enrolled -> "Enrolled — abhi paused hai"
                            else -> "Enroll karein taaki koi aur na bol sake"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (voiceLockState.enabled) EmeraldPulse else AmberGold,
                    )
                }
                Switch(
                    checked = voiceLockState.enabled,
                    enabled = voiceLockState.enrolled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("voice_lock_toggle"),
                )
            }

            if (voiceLockState.enrolled) {
                Text(
                    text = "Strictness Level",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VoiceLockStrictness.entries.forEach { level ->
                        FilterChip(
                            selected = voiceLockState.strictness == level,
                            onClick = { onSelectStrictness(level) },
                            label = { Text(level.label) },
                        )
                    }
                }

                Text(
                    text = "Re-verify Window",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0 to "Every command", 30 to "30 sec", 60 to "60 sec").forEach { (sec, label) ->
                        FilterChip(
                            selected = voiceLockState.sessionWindowSec == sec,
                            onClick = { onSelectSessionWindow(sec) },
                            label = { Text(label) },
                        )
                    }
                }

                voiceLockState.lastScore?.let { score ->
                    val pct = (score * 100).roundToInt()
                    val matched = voiceLockState.lastVerified == true
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (matched) EmeraldPulse else CrimsonAlert).copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (matched) "Last voice check: $pct% match ✓" else "Last attempt blocked: $pct% match",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (matched) EmeraldPulse else CrimsonAlert,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenEnroll,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Re-enroll")
                    }
                    OutlinedButton(
                        onClick = onLockNow,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Lock Now")
                    }
                }

                OutlinedButton(
                    onClick = onClearVoiceprint,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = CrimsonAlert)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete On-Device Voiceprint", color = CrimsonAlert)
                }
            } else {
                Button(
                    onClick = onOpenEnroll,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPulse,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("enroll_voice_button"),
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Enroll $preferredName's Voice (3 Samples)", fontWeight = FontWeight.Bold)
                }
            }

            Text(
                text = "100% private: Aapka acoustic voiceprint sirf is phone mein store hota hai, cloud par nahi jaata. Shant jagah par sabse accurate kaam karta hai.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceEnrollSheet(
    preferredName: String,
    voiceLockState: VoiceLockState,
    captureLevel: Float,
    onRecordSample: () -> Unit,
    onResetEnrollment: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var completedCount by remember { mutableIntStateOf(0) }
    var micDenied by remember { mutableStateOf(false) }

    val phrases = remember(preferredName) {
        listOf(
            "\"Hello Vayu, main $preferredName hoon\"",
            "\"Aaj mera schedule aur zaroori kaam batao\"",
            "\"Vayu, sirf meri aawaz hi sunna\"",
        )
    }

    val currentStep = ((voiceLockState.captureProgress * 3f).roundToInt()).coerceIn(0, 3)
    if (!voiceLockState.enrolling && currentStep > completedCount && !voiceLockState.enrolled) {
        completedCount = currentStep
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                micDenied = false
                onRecordSample()
            } else {
                micDenied = true
            }
        },
    )

    val triggerRecord = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            onRecordSample()
        } else {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!voiceLockState.enrolling) {
                onResetEnrollment()
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        if (voiceLockState.enrolled && voiceLockState.lastVerified == true && completedCount >= 2)
                            EmeraldPulse.copy(alpha = 0.2f)
                        else CyanArc.copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (voiceLockState.enrolling) Icons.Default.GraphicEq
                    else if (voiceLockState.captureProgress >= 1f && voiceLockState.enrolled) Icons.Default.CheckCircle
                    else Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (voiceLockState.enrolling) EmeraldPulse else CyanArc,
                    modifier = Modifier.size(32.dp),
                )
            }

            Text(
                text = "Voice Lock Setup",
                style = MaterialTheme.typography.headlineSmall,
            )

            val doneSamples = if (voiceLockState.enrolling) completedCount else {
                if (voiceLockState.captureProgress >= 1f && voiceLockState.enrolled) 3
                else (voiceLockState.captureProgress * 3f).roundToInt().coerceIn(0, 2)
            }

            if (doneSamples < 3) {
                Text(
                    text = "Sample ${doneSamples + 1} of 3 • Neeche likha phrase natural aawaz mein boliye:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, CyanArc.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = phrases[doneSamples.coerceIn(0, 2)],
                        style = MaterialTheme.typography.titleMedium,
                        color = CyanArc,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                Text(
                    text = "Badhai ho, $preferredName! Voice Lock ready hai. Ab Vayu sirf aapki aawaz sunega.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EmeraldPulse,
                    textAlign = TextAlign.Center,
                )
            }

            if (voiceLockState.enrolling) {
                LinearProgressIndicator(
                    progress = { voiceLockState.captureProgress },
                    color = EmeraldPulse,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                )
                Text(
                    text = "Listening… ${(captureLevel * 100).roundToInt()}% level",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldPulse,
                )
            }

            voiceLockState.statusNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (note.contains("fail", true) || note.contains("dheemi", true)) AmberGold
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            if (micDenied) {
                Text(
                    text = "Microphone permission allow kijiye voiceprint record karne ke liye.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonAlert,
                    textAlign = TextAlign.Center,
                )
            }

            if (doneSamples < 3) {
                Button(
                    onClick = triggerRecord,
                    enabled = !voiceLockState.enrolling,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPulse,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("record_voice_sample_button"),
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (voiceLockState.enrolling) "Recording (2.8s)…" else "Record Sample ${doneSamples + 1}/3",
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanArc,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
