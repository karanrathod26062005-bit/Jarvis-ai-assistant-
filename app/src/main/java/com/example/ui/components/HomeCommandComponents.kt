package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ActionType
import com.example.data.ChatMessage
import com.example.data.MessageRole
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CyanArc
import com.example.ui.theme.EmeraldPulse
import java.util.Locale

private val YouTubeAccent = Color(0xFFFF4D6D)

@Composable
fun HeroCommandStage(
    orbState: OrbState,
    rmsLevel: Float,
    isCompact: Boolean,
    recordingElapsedSec: Float,
    speechDetected: Boolean,
    statusHeadline: String,
    statusSubtext: String,
    statusColor: Color,
    ttsReady: Boolean,
    ttsStatus: String,
    onOrbClick: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bracketColor = when (orbState) {
        OrbState.LISTENING -> EmeraldPulse
        OrbState.THINKING -> AmberGold
        OrbState.SPEAKING -> CyanArc
        OrbState.IDLE -> CyanArc.copy(alpha = 0.65f)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(bracketColor.copy(alpha = 0.45f), Color.White.copy(alpha = 0.05f))
            ),
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        bracketColor.copy(alpha = if (orbState == OrbState.IDLE) 0.12f else 0.22f),
                        Color(0xFF0C162B),
                        Color(0xFF070D19),
                    ),
                )
            )
            .drawBehind {
                // Crisp precision Jarvis HUD corner brackets
                val len = 20.dp.toPx()
                val stroke = 2.4.dp.toPx()
                val pad = 10.dp.toPx()
                val w = size.width
                val h = size.height

                // Top-left
                drawLine(bracketColor, Offset(pad, pad), Offset(pad + len, pad), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(pad, pad), Offset(pad, pad + len), stroke, StrokeCap.Round)
                // Top-right
                drawLine(bracketColor, Offset(w - pad, pad), Offset(w - pad - len, pad), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(w - pad, pad), Offset(w - pad, pad + len), stroke, StrokeCap.Round)
                // Bottom-left
                drawLine(bracketColor, Offset(pad, h - pad), Offset(pad + len, h - pad), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(pad, h - pad), Offset(pad, h - pad - len), stroke, StrokeCap.Round)
                // Bottom-right
                drawLine(bracketColor, Offset(w - pad, h - pad), Offset(w - pad - len, h - pad), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(w - pad, h - pad), Offset(w - pad, h - pad - len), stroke, StrokeCap.Round)
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (isCompact) 14.dp else 18.dp),
        ) {
            // Top Telemetry Micro-Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = bracketColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, bracketColor.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = bracketColor,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = if (orbState == OrbState.LISTENING) {
                                String.format(Locale.US, "REC • %.1fs", recordingElapsedSec)
                            } else {
                                "HD AI MIC"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = bracketColor,
                        )
                    }
                }

                if (orbState == OrbState.LISTENING && speechDetected) {
                    Surface(
                        shape = CircleShape,
                        color = EmeraldPulse.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, EmeraldPulse.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = "VOICE LOCKED IN",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldPulse,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    Text(
                        text = if (ttsReady) "VOICE READY" else "INIT VOICE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (ttsReady) CyanArc.copy(alpha = 0.78f) else AmberGold,
                    )
                }
            }

            Spacer(Modifier.height(if (isCompact) 6.dp else 10.dp))

            VayuOrb(
                orbState = orbState,
                rmsLevel = rmsLevel,
                orbSize = if (isCompact) 136.dp else 192.dp,
                onClick = onOrbClick,
            )

            Spacer(Modifier.height(8.dp))

            AudioWaveformBars(
                orbState = orbState,
                rmsLevel = rmsLevel,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = statusHeadline,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = statusColor,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = statusSubtext,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (!ttsReady && ttsStatus.contains("unavailable", ignoreCase = true)) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = CircleShape,
                    color = AmberGold.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable(onClick = onOpenTtsSettings),
                ) {
                    Text(
                        text = "Voice engine off • Tap to open TTS Settings",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberGold,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun QuickActionStrip(
    onYouTube: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuickActionTile(
            label = "YOUTUBE",
            icon = Icons.Default.PlayArrow,
            accent = YouTubeAccent,
            onClick = onYouTube,
            tag = "quick_youtube_tile",
            modifier = Modifier.weight(1f),
        )
        QuickActionTile(
            label = "CALL",
            icon = Icons.Default.Call,
            accent = EmeraldPulse,
            onClick = onCall,
            tag = "quick_call_tile",
            modifier = Modifier.weight(1f),
        )
        QuickActionTile(
            label = "WHATSAPP",
            icon = Icons.Default.Chat,
            accent = CyanArc,
            onClick = onWhatsApp,
            tag = "quick_whatsapp_tile",
            modifier = Modifier.weight(1f),
        )
        QuickActionTile(
            label = "ALARM",
            icon = Icons.Default.Alarm,
            accent = AmberGold,
            onClick = onAlarm,
            tag = "quick_alarm_tile",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f)),
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.12f), Color.Transparent)
                    )
                )
                .padding(vertical = 13.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun EmptyWelcomeCard(
    preferredName: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            Brush.horizontalGradient(
                listOf(CyanArc.copy(alpha = 0.50f), EmeraldPulse.copy(alpha = 0.32f))
            ),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(CyanArc.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = CyanArc,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Kahiye $preferredName, kya order hai?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Ab HD AI Mic seedhe aapki Hindi/Hinglish aawaz sunta hai — YouTube chalana ho, yaad rakhwana ho ki kya lena hai, ya WhatsApp/mail reply draft karna ho, bas orb dabakar boliye.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ChatBubble(
    message: ChatMessage,
    onSpeak: () -> Unit,
    onDispatchAction: (ActionType, String, String, String) -> Unit,
) {
    val isUser = MessageRole.fromRaw(message.role) == MessageRole.USER
    val actionType = ActionType.fromRaw(message.actionType)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!isUser) {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp, bottom = 4.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(CyanArc.copy(alpha = 0.36f), EmeraldPulse.copy(alpha = 0.25f)))
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "V",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanArc,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = if (isUser) 20.dp else 6.dp,
                    bottomEnd = if (isUser) 6.dp else 20.dp,
                ),
                color = if (isUser) {
                    Color(0xFF0E2C3E)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                border = BorderStroke(
                    1.dp,
                    if (isUser) CyanArc.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier
                    .widthIn(max = 312.dp)
                    .then(
                        if (!isUser) {
                            Modifier.drawBehind {
                                // Luminous left accent stripe for Vayu responses
                                drawLine(
                                    color = CyanArc,
                                    start = Offset(4.dp.toPx(), 14.dp.toPx()),
                                    end = Offset(4.dp.toPx(), size.height - 14.dp.toPx()),
                                    strokeWidth = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                        } else {
                            Modifier
                        }
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(
                        start = if (isUser) 14.dp else 18.dp,
                        end = 14.dp,
                        top = 12.dp,
                        bottom = if (isUser) 12.dp else 6.dp,
                    )
                ) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    if (!isUser && actionType != ActionType.NONE) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CyanArc.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, CyanArc.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDispatchAction(
                                        actionType,
                                        message.actionTarget,
                                        message.actionPayload,
                                        message.actionTitle,
                                    )
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(CyanArc.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = actionIcon(actionType),
                                        contentDescription = null,
                                        tint = CyanArc,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = message.actionTitle.ifBlank { actionType.label },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = CyanArc,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = CyanArc,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    if (!isUser) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "VAYU AI",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = CyanArc.copy(alpha = 0.72f),
                            )
                            IconButton(
                                onClick = onSpeak,
                                modifier = Modifier.testTag("speak_reply_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Read reply aloud",
                                    tint = CyanArc,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InlineNoticeBanner(
    text: String,
    color: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    Surface(
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = color,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = color,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun actionIcon(type: ActionType): ImageVector = when (type) {
    ActionType.YOUTUBE -> Icons.Default.PlayArrow
    ActionType.WHATSAPP -> Icons.Default.Chat
    ActionType.CALL -> Icons.Default.Call
    ActionType.SMS -> Icons.Default.Sms
    ActionType.EMAIL -> Icons.Default.Email
    ActionType.CALENDAR -> Icons.Default.CalendarToday
    ActionType.ALARM -> Icons.Default.Alarm
    ActionType.TIMER -> Icons.Default.Timer
    ActionType.NONE -> Icons.Default.PlayArrow
}
