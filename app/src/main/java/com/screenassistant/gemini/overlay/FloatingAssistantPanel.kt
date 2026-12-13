package com.screenassistant.gemini.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.screenassistant.gemini.R
import com.screenassistant.gemini.ui.theme.AmberWarning
import com.screenassistant.gemini.ui.theme.BrightCyan
import com.screenassistant.gemini.ui.theme.DeepCharcoal
import com.screenassistant.gemini.ui.theme.DeepCyanContainer
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.ElevatedSurface
import com.screenassistant.gemini.ui.theme.EmeraldActive
import com.screenassistant.gemini.ui.theme.FrostWhite
import com.screenassistant.gemini.ui.theme.IndigoAccent
import com.screenassistant.gemini.ui.theme.LuminousBlue
import com.screenassistant.gemini.ui.theme.MutedSlate
import com.screenassistant.gemini.ui.theme.ObsidianBlack
import com.screenassistant.gemini.ui.theme.RoseContainer
import com.screenassistant.gemini.ui.theme.RoseError
import com.screenassistant.gemini.ui.theme.SubtleBorder
import com.screenassistant.gemini.ui.theme.SurfaceCard
import com.screenassistant.gemini.voice.AssistantVoiceState
import com.screenassistant.gemini.voice.VoiceEngineMode

data class PanelMessageItem(
    val id: String,
    val role: String, // "user" or "assistant"
    val text: String,
    val hasScreenContext: Boolean = false
)

data class FloatingPanelUiState(
    val voiceState: AssistantVoiceState = AssistantVoiceState.IDLE,
    val engineMode: VoiceEngineMode = VoiceEngineMode.FIREBASE_AI_LOGIC,
    val micAmplitude: Float = 0f,
    val outputAmplitude: Float = 0f,
    val isMicMuted: Boolean = false,
    val isSpeakerMuted: Boolean = false,
    val messages: List<PanelMessageItem> = emptyList(),
    val livePartialUserTranscript: String = "",
    val livePartialAssistantTranscript: String = "",
    val screenContextLabel: String = "No screen captured yet",
    val hasScreenContext: Boolean = false,
    val statusNotice: String? = null
)

/**
 * Voice-first floating dark glassmorphic assistant panel.
 * Deliberately omits chat composers, Ask Another Question buttons, and minimize controls.
 */
@Composable
fun FloatingAssistantPanel(
    state: FloatingPanelUiState,
    onToggleMic: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onRefreshScreen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(
        state.messages.size,
        state.livePartialUserTranscript,
        state.livePartialAssistantTranscript
    ) {
        val totalItems = state.messages.size +
            (if (state.livePartialUserTranscript.isNotBlank()) 1 else 0) +
            (if (state.livePartialAssistantTranscript.isNotBlank()) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    val panelShape = RoundedCornerShape(22.dp)
    val panelGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xF50B111E),
            Color(0xF7070B13)
        )
    )

    Box(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(panelShape)
            .background(panelGradient)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ElectricCyan.copy(alpha = 0.42f),
                        SubtleBorder.copy(alpha = 0.65f)
                    )
                ),
                shape = panelShape
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // 1. Panel Header
            PanelHeader(
                voiceState = state.voiceState,
                engineMode = state.engineMode,
                onClose = onClose
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Main Animated Voice Orb Visualization
            VoiceOrbVisualizer(
                voiceState = state.voiceState,
                micAmplitude = state.micAmplitude,
                outputAmplitude = state.outputAmplitude
            )

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Explicit Screen Context Indicator Pill
            ScreenContextBadge(
                label = state.screenContextLabel,
                hasScreenContext = state.hasScreenContext
            )

            AnimatedVisibility(
                visible = !state.statusNotice.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = if (state.voiceState == AssistantVoiceState.ERROR) RoseContainer else DeepCyanContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text(
                        text = state.statusNotice.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.voiceState == AssistantVoiceState.ERROR) Color(0xFFFFCBD6) else BrightCyan,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.55f))

            // 4. Scrollable Continuous Conversation Display
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 230.dp)
            ) {
                if (
                    state.messages.isEmpty() &&
                    state.livePartialUserTranscript.isBlank() &&
                    state.livePartialAssistantTranscript.isBlank()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (state.voiceState) {
                                AssistantVoiceState.MUTED -> "Microphone is muted. Unmute to continue speaking."
                                AssistantVoiceState.CONNECTING -> "Establishing direct Gemini voice connection…"
                                else -> "Speak naturally in Hindi or English.\nAsk anything about your current screen."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            ConversationTurnBubble(
                                isUser = msg.role == "user",
                                text = msg.text,
                                isLivePartial = false,
                                hasScreenBadge = msg.hasScreenContext && msg.role == "user"
                            )
                        }

                        if (state.livePartialUserTranscript.isNotBlank()) {
                            item(key = "live_user") {
                                ConversationTurnBubble(
                                    isUser = true,
                                    text = state.livePartialUserTranscript,
                                    isLivePartial = true,
                                    hasScreenBadge = false
                                )
                            }
                        }

                        if (state.livePartialAssistantTranscript.isNotBlank()) {
                            item(key = "live_assistant") {
                                ConversationTurnBubble(
                                    isUser = false,
                                    text = state.livePartialAssistantTranscript,
                                    isLivePartial = true,
                                    hasScreenBadge = false
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.55f))
            Spacer(modifier = Modifier.height(12.dp))

            // 5. Voice-First Bottom Controls (Mic, Speaker, Refresh Screen, Close — NO minimize / NO composer)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PanelControlAction(
                    icon = if (state.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (state.isMicMuted) "Unmute" else "Mute Mic",
                    contentDescription = stringResource(
                        id = if (state.isMicMuted) R.string.cd_mic_unmute else R.string.cd_mic_mute
                    ),
                    containerColor = if (state.isMicMuted) RoseContainer else DeepCyanContainer,
                    contentColor = if (state.isMicMuted) RoseError else ElectricCyan,
                    borderColor = if (state.isMicMuted) RoseError.copy(alpha = 0.5f) else ElectricCyan.copy(alpha = 0.45f),
                    testTag = "panel_mic_toggle",
                    onClick = onToggleMic
                )

                PanelControlAction(
                    icon = if (state.isSpeakerMuted) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    label = if (state.isSpeakerMuted) "Muted" else "Speaker",
                    contentDescription = stringResource(
                        id = if (state.isSpeakerMuted) R.string.cd_speaker_unmute else R.string.cd_speaker_mute
                    ),
                    containerColor = if (state.isSpeakerMuted) Color(0xFF2B2212) else SurfaceCard,
                    contentColor = if (state.isSpeakerMuted) AmberWarning else FrostWhite,
                    borderColor = if (state.isSpeakerMuted) AmberWarning.copy(alpha = 0.5f) else SubtleBorder,
                    testTag = "panel_speaker_toggle",
                    onClick = onToggleSpeaker
                )

                PanelControlAction(
                    icon = Icons.Rounded.Refresh,
                    label = "Refresh",
                    contentDescription = stringResource(id = R.string.cd_refresh_screen),
                    containerColor = SurfaceCard,
                    contentColor = BrightCyan,
                    borderColor = SubtleBorder,
                    testTag = "panel_refresh_screen",
                    onClick = onRefreshScreen
                )

                PanelControlAction(
                    icon = Icons.Rounded.Close,
                    label = "Close",
                    contentDescription = stringResource(id = R.string.cd_close_panel),
                    containerColor = Color(0xFF201520),
                    contentColor = RoseError,
                    borderColor = RoseError.copy(alpha = 0.4f),
                    testTag = "panel_close_button",
                    onClick = onClose
                )
            }
        }
    }
}

@Composable
private fun PanelHeader(
    voiceState: AssistantVoiceState,
    engineMode: VoiceEngineMode,
    onClose: () -> Unit
) {
    val statusText = when (voiceState) {
        AssistantVoiceState.CONNECTING -> stringResource(R.string.state_connecting)
        AssistantVoiceState.LISTENING -> stringResource(R.string.state_listening)
        AssistantVoiceState.PROCESSING -> stringResource(R.string.state_processing)
        AssistantVoiceState.SPEAKING -> stringResource(R.string.state_speaking)
        AssistantVoiceState.MUTED -> stringResource(R.string.state_muted)
        AssistantVoiceState.RECONNECTING -> stringResource(R.string.state_reconnecting)
        AssistantVoiceState.ERROR -> stringResource(R.string.state_error)
        AssistantVoiceState.IDLE -> stringResource(R.string.state_idle)
    }

    val statusColor = when (voiceState) {
        AssistantVoiceState.LISTENING -> ElectricCyan
        AssistantVoiceState.PROCESSING -> IndigoAccent
        AssistantVoiceState.SPEAKING -> EmeraldActive
        AssistantVoiceState.MUTED -> MutedSlate
        AssistantVoiceState.CONNECTING, AssistantVoiceState.RECONNECTING -> LuminousBlue
        AssistantVoiceState.ERROR -> RoseError
        AssistantVoiceState.IDLE -> BrightCyan
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(ElevatedSurface)
                .border(1.dp, ElectricCyan.copy(alpha = 0.35f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_ai_bubble),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.panel_title),
                style = MaterialTheme.typography.titleMedium,
                color = FrostWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor
                )
                Text(
                    text = "•",
                    style = MaterialTheme.typography.labelMedium,
                    color = MutedSlate
                )
                Text(
                    text = when (engineMode) {
                        VoiceEngineMode.FIREBASE_AI_LOGIC -> "Firebase AI"
                        VoiceEngineMode.LIVE_API -> "Live API"
                        VoiceEngineMode.STANDARD_FALLBACK -> "Voice Fallback"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSlate
                )
            }
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .size(48.dp)
                .testTag("panel_close_top_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close_panel),
                tint = MutedSlate
            )
        }
    }
}

@Composable
private fun ScreenContextBadge(
    label: String,
    hasScreenContext: Boolean
) {
    Surface(
        color = if (hasScreenContext) Color(0xFF0E2238) else ElevatedSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (hasScreenContext) ElectricCyan.copy(alpha = 0.3f) else SubtleBorder.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ScreenshotMonitor,
                contentDescription = null,
                tint = if (hasScreenContext) ElectricCyan else MutedSlate,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (hasScreenContext) BrightCyan else MutedSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ConversationTurnBubble(
    isUser: Boolean,
    text: String,
    isLivePartial: Boolean,
    hasScreenBadge: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Text(
            text = if (isUser) "You" else "Gemini",
            style = MaterialTheme.typography.labelSmall,
            color = if (isUser) ElectricCyan else MutedSlate,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Surface(
            color = if (isUser) Color(0xFF102A45) else SurfaceCard,
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp
            ),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .border(
                    width = 1.dp,
                    color = if (isUser) ElectricCyan.copy(alpha = 0.28f) else SubtleBorder.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (isUser) 14.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 14.dp
                    )
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontStyle = if (isLivePartial) FontStyle.Italic else FontStyle.Normal
                    ),
                    color = if (isLivePartial) FrostWhite.copy(alpha = 0.8f) else FrostWhite
                )
                if (hasScreenBadge) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "With screen context",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelControlAction(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            onClick = onClick,
            color = containerColor,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .size(50.dp)
                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MutedSlate
        )
    }
}
