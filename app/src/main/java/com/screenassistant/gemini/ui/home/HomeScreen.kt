package com.screenassistant.gemini.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.screenassistant.gemini.R
import com.screenassistant.gemini.data.database.ConversationEntity
import com.screenassistant.gemini.data.preferences.ApiConnectionState
import com.screenassistant.gemini.ui.theme.AmberWarning
import com.screenassistant.gemini.ui.theme.BrightCyan
import com.screenassistant.gemini.ui.theme.DeepCharcoal
import com.screenassistant.gemini.ui.theme.DeepCyanContainer
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.ElevatedSurface
import com.screenassistant.gemini.ui.theme.EmeraldActive
import com.screenassistant.gemini.ui.theme.EmeraldContainer
import com.screenassistant.gemini.ui.theme.FrostWhite
import com.screenassistant.gemini.ui.theme.LuminousBlue
import com.screenassistant.gemini.ui.theme.MutedSlate
import com.screenassistant.gemini.ui.theme.ObsidianBlack
import com.screenassistant.gemini.ui.theme.RoseContainer
import com.screenassistant.gemini.ui.theme.RoseError
import com.screenassistant.gemini.ui.theme.SubtleBorder
import com.screenassistant.gemini.ui.theme.SurfaceCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    state: HomeUiState,
    onStartAssistant: () -> Unit,
    onStopAssistant: () -> Unit,
    onOpenVoicePanel: () -> Unit,
    onSubmitQuickAsk: (String) -> Unit,
    onClearQuickAsk: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onOpenConversation: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Hero Branding & Status Card
            item {
                HeroDashboardCard(
                    state = state,
                    onStartAssistant = onStartAssistant,
                    onStopAssistant = onStopAssistant,
                    onOpenVoicePanel = onOpenVoicePanel
                )
            }

            // 2. Direct Quick Ask Gemini Card (Powered by Firebase AI Logic)
            item {
                QuickAskGeminiCard(
                    quickAskState = state.quickAskState,
                    activeModelId = state.selectedModelId,
                    onSubmitPrompt = onSubmitQuickAsk,
                    onClearResult = onClearQuickAsk
                )
            }

            // 3. Readiness & Permissions Overview
            item {
                ReadinessStrip(
                    state = state,
                    onOverlayClick = onRequestOverlayPermission,
                    onMicClick = onRequestMicPermission,
                    onApiClick = onNavigateToSettings
                )
            }

            // 4. Quick Navigation Grid
            item {
                QuickNavigationRow(
                    onHistoryClick = onNavigateToHistory,
                    onSettingsClick = onNavigateToSettings,
                    onAboutClick = onNavigateToAbout
                )
            }

            // 4. Recent Conversations Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.recent_conversations_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = FrostWhite
                    )
                    if (state.recentConversations.isNotEmpty()) {
                        Text(
                            text = "View all",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onNavigateToHistory)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (state.recentConversations.isEmpty()) {
                item {
                    EmptyRecentCard()
                }
            } else {
                items(state.recentConversations, key = { it.id }) { conversation ->
                    RecentConversationCard(
                        conversation = conversation,
                        onClick = { onOpenConversation(conversation.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun HeroDashboardCard(
    state: HomeUiState,
    onStartAssistant: () -> Unit,
    onStopAssistant: () -> Unit,
    onOpenVoicePanel: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DeepCharcoal)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        ElectricCyan.copy(alpha = 0.45f),
                        SubtleBorder.copy(alpha = 0.55f)
                    )
                ),
                shape = shape
            )
    ) {
        // Subtle atmospheric banner backdrop
        Image(
            painter = painterResource(id = R.drawable.img_assistant_hero_1797095061268),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.42f,
            modifier = Modifier.matchParentSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xF2080D18),
                            Color(0xD80A1220),
                            Color(0xA60B1526)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ElevatedSurface.copy(alpha = 0.9f))
                        .border(1.dp, ElectricCyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_ai_bubble),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = FrostWhite
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = BrightCyan.copy(alpha = 0.85f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Dual Status Badges: Assistant Status + Gemini API Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusPill(
                    label = "Assistant",
                    value = if (state.isAssistantActive) {
                        stringResource(R.string.assistant_status_active)
                    } else {
                        stringResource(R.string.assistant_status_inactive)
                    },
                    dotColor = if (state.isAssistantActive) EmeraldActive else MutedSlate,
                    containerColor = if (state.isAssistantActive) EmeraldContainer else ElevatedSurface,
                    modifier = Modifier.weight(1f)
                )

                val (apiLabel, apiColor, apiBg) = when (state.apiConnectionState) {
                    ApiConnectionState.CONNECTED -> Triple(
                        stringResource(R.string.api_status_connected),
                        EmeraldActive,
                        EmeraldContainer
                    )
                    ApiConnectionState.KEY_SAVED -> Triple(
                        stringResource(R.string.api_status_configured),
                        ElectricCyan,
                        DeepCyanContainer
                    )
                    ApiConnectionState.TESTING -> Triple("Testing…", LuminousBlue, DeepCyanContainer)
                    ApiConnectionState.ERROR -> Triple(
                        stringResource(R.string.api_status_error),
                        RoseError,
                        RoseContainer
                    )
                    ApiConnectionState.NOT_CONFIGURED -> Triple(
                        stringResource(R.string.api_status_not_configured),
                        AmberWarning,
                        Color(0xFF2B200B)
                    )
                }
                StatusPill(
                    label = "Gemini API",
                    value = apiLabel,
                    dotColor = apiColor,
                    containerColor = apiBg,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (state.preferLiveApi) {
                    "Mode: Direct Live Voice API • ${state.selectedModelId}"
                } else {
                    "Engine: Firebase AI Logic • ${state.selectedModelId}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Primary Start / Stop Action Controls
            Button(
                onClick = onStartAssistant,
                enabled = !state.isAssistantActive,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBlack,
                    disabledContainerColor = DeepCyanContainer,
                    disabledContentColor = BrightCyan.copy(alpha = 0.7f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("home_start_assistant_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.isAssistantActive) {
                        "Floating Bubble Active"
                    } else {
                        stringResource(R.string.action_start_assistant)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.isAssistantActive) {
                    OutlinedButton(
                        onClick = onOpenVoicePanel,
                        shape = RoundedCornerShape(13.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = SolidColor(ElectricCyan.copy(alpha = 0.55f))
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrightCyan),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_open_panel_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Voice Panel",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                OutlinedButton(
                    onClick = onStopAssistant,
                    enabled = state.isAssistantActive,
                    shape = RoundedCornerShape(13.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = state.isAssistantActive).copy(
                        brush = SolidColor(
                            if (state.isAssistantActive) RoseError.copy(alpha = 0.6f)
                            else SubtleBorder.copy(alpha = 0.45f)
                        )
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = RoseError,
                        disabledContentColor = MutedSlate.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_stop_assistant_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_stop_assistant),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    value: String,
    dotColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor.copy(alpha = 0.9f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.border(1.dp, dotColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MutedSlate
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    color = FrostWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickAskGeminiCard(
    quickAskState: QuickAskUiState,
    activeModelId: String,
    onSubmitPrompt: (String) -> Unit,
    onClearResult: () -> Unit
) {
    var promptDraft by rememberSaveable { mutableStateOf("") }
    val isBusy = quickAskState is QuickAskUiState.Loading || quickAskState is QuickAskUiState.Streaming

    Surface(
        color = ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.quick_ask_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = FrostWhite
                    )
                }
                if (quickAskState !is QuickAskUiState.Idle) {
                    IconButton(
                        onClick = onClearResult,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("home_quick_ask_clear")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear Gemini response",
                            tint = MutedSlate,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.quick_ask_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate.copy(alpha = 0.75f)
                        )
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = SubtleBorder,
                        focusedContainerColor = SurfaceCard,
                        unfocusedContainerColor = SurfaceCard,
                        focusedTextColor = FrostWhite,
                        unfocusedTextColor = FrostWhite
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_quick_ask_input")
                )

                Button(
                    onClick = {
                        val toSend = promptDraft.trim()
                        if (toSend.isNotEmpty()) {
                            onSubmitPrompt(toSend)
                            promptDraft = ""
                        }
                    },
                    enabled = !isBusy && promptDraft.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianBlack,
                        disabledContainerColor = DeepCyanContainer,
                        disabledContentColor = MutedSlate
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("home_quick_ask_send")
                ) {
                    if (quickAskState is QuickAskUiState.Loading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = ElectricCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send prompt to Gemini",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            when (quickAskState) {
                QuickAskUiState.Idle -> {
                    Text(
                        text = "Instant streaming via Firebase AI Logic ($activeModelId)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate
                    )
                }
                QuickAskUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Gemini is thinking…",
                            style = MaterialTheme.typography.bodySmall,
                            color = BrightCyan
                        )
                    }
                }
                is QuickAskUiState.Streaming -> {
                    Surface(
                        color = SurfaceCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ElectricCyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = quickAskState.partialText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = FrostWhite,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is QuickAskUiState.Success -> {
                    Surface(
                        color = SurfaceCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, EmeraldActive.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = quickAskState.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FrostWhite
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val fallbackTag = if (quickAskState.usedFallback) " • auto-fallback" else ""
                            Text(
                                text = "Powered by ${quickAskState.modelUsed}$fallbackTag • Saved to History",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldActive
                            )
                        }
                    }
                }
                is QuickAskUiState.Error -> {
                    Surface(
                        color = RoseContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, RoseError.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = quickAskState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFCBD6),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessStrip(
    state: HomeUiState,
    onOverlayClick: () -> Unit,
    onMicClick: () -> Unit,
    onApiClick: () -> Unit
) {
    Surface(
        color = ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "System Readiness",
                style = MaterialTheme.typography.titleSmall,
                color = MutedSlate
            )
            ReadinessRowItem(
                icon = Icons.Rounded.AutoAwesome,
                title = "Gemini API (Firebase AI Logic)",
                subtitle = if (state.apiConnectionState == ApiConnectionState.ERROR) {
                    state.apiConnectionMessage.ifBlank { "Tap Settings to test connection" }
                } else {
                    "Ready • App Check protected, no API key required"
                },
                isReady = state.apiConnectionState != ApiConnectionState.ERROR,
                onClick = onApiClick
            )
            ReadinessRowItem(
                icon = Icons.Rounded.Layers,
                title = "Floating Overlay Permission",
                subtitle = if (state.hasOverlayPermission) "Granted • Bubble can appear over apps"
                else "Tap to enable display over other apps",
                isReady = state.hasOverlayPermission,
                onClick = onOverlayClick
            )
            ReadinessRowItem(
                icon = Icons.Rounded.Mic,
                title = "Microphone Permission",
                subtitle = if (state.hasMicPermission) "Granted • Ready for Hindi & English voice"
                else "Tap to grant microphone access",
                isReady = state.hasMicPermission,
                onClick = onMicClick
            )
        }
    }
}

@Composable
private fun ReadinessRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceCard.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isReady) ElectricCyan else AmberWarning,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = FrostWhite
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = if (isReady) "Ready" else "Action needed",
            tint = if (isReady) EmeraldActive else AmberWarning,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun QuickNavigationRow(
    onHistoryClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAboutClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuickNavTile(
            icon = Icons.Outlined.History,
            label = stringResource(R.string.nav_history),
            testTag = "home_nav_history",
            onClick = onHistoryClick,
            modifier = Modifier.weight(1f)
        )
        QuickNavTile(
            icon = Icons.Outlined.Settings,
            label = stringResource(R.string.nav_settings),
            testTag = "home_nav_settings",
            onClick = onSettingsClick,
            modifier = Modifier.weight(1f)
        )
        QuickNavTile(
            icon = Icons.Outlined.Info,
            label = stringResource(R.string.nav_about),
            testTag = "home_nav_about",
            onClick = onAboutClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickNavTile(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = ElevatedSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(74.dp)
            .border(1.dp, SubtleBorder.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = ElectricCyan,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = FrostWhite
            )
        }
    }
}

@Composable
private fun RecentConversationCard(
    conversation: ConversationEntity,
    onClick: () -> Unit
) {
    val dateFormatter = SimpleDateFormat("MMM d • HH:mm", Locale.getDefault())
    Surface(
        onClick = onClick,
        color = ElevatedSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = FrostWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (conversation.lastMessagePreview.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = conversation.lastMessagePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${dateFormatter.format(Date(conversation.updatedAt))} • ${conversation.language.uppercase(Locale.US)} • ${conversation.messageCount} turns",
                    style = MaterialTheme.typography.labelSmall,
                    color = BrightCyan.copy(alpha = 0.78f)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open conversation",
                tint = MutedSlate
            )
        }
    }
}

@Composable
private fun EmptyRecentCard() {
    Surface(
        color = ElevatedSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = ElectricCyan.copy(alpha = 0.7f),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.recent_conversations_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate
            )
        }
    }
}
