package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CyanArc
import com.example.ui.theme.EmeraldPulse
import java.util.Locale

@Composable
fun JarvisMicDialog(
    preferredName: String,
    listening: Boolean,
    rmsLevel: Float,
    elapsedSec: Float,
    speechDetected: Boolean,
    onStopAndSend: () -> Unit,
    onUseSystemDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeColor = if (speechDetected) EmeraldPulse else CyanArc
    val orbState = if (listening) OrbState.LISTENING else OrbState.THINKING

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF0A1224),
            border = BorderStroke(
                width = 1.5.dp,
                brush = Brush.verticalGradient(
                    listOf(activeColor.copy(alpha = 0.7f), CyanArc.copy(alpha = 0.25f))
                ),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("jarvis_mic_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                activeColor.copy(alpha = 0.16f),
                                Color(0xFF0A1224),
                            )
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = activeColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, activeColor.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(activeColor),
                            )
                            Text(
                                text = String.format(Locale.US, "HD MIC • %.1fs", elapsedSec),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = activeColor,
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_mic_dialog_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel recording",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                VayuOrb(
                    orbState = orbState,
                    rmsLevel = rmsLevel,
                    orbSize = 168.dp,
                    onClick = onStopAndSend,
                )

                Spacer(Modifier.height(12.dp))

                AudioWaveformBars(
                    orbState = orbState,
                    rmsLevel = rmsLevel,
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    text = when {
                        speechDetected -> "Aawaz clearly aa rahi hai!"
                        listening -> "Boliye, $preferredName…"
                        else -> "Processing your voice…"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (speechDetected) EmeraldPulse else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = "Studio Auto-Gain (up to 24×) + Tap-Noise Filter ON.\nHindi, Hinglish ya English — natural boliye.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(12.dp))

                // Signal Quality Meter Pill
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, activeColor.copy(alpha = 0.28f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = if (rmsLevel > 0.18f) EmeraldPulse else AmberGold,
                            modifier = Modifier.size(16.dp),
                        )
                        val pct = (rmsLevel * 100).toInt().coerceIn(0, 100)
                        Text(
                            text = when {
                                pct == 0 -> "0% Signal — Check phone/browser mic!"
                                pct >= 18 -> "Strong Signal • $pct%"
                                else -> "Mic Level • $pct% (speak louder)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (pct >= 18) EmeraldPulse else AmberGold,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Primary Stop & Send Button
                Button(
                    onClick = onStopAndSend,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPulse,
                        contentColor = Color(0xFF041A12),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("mic_dialog_send_button"),
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Done — Send to Vayu", fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(10.dp))

                // Secondary Google System Dialog Fallback
                OutlinedButton(
                    onClick = onUseSystemDialog,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CyanArc.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("mic_dialog_system_fallback_button"),
                ) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = CyanArc, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Use Google Voice Dialog", color = CyanArc)
                }
            }
        }
    }
}
