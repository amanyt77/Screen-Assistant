package com.screenassistant.gemini.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.screenassistant.gemini.R
import com.screenassistant.gemini.ai.GeminiModelInfo
import com.screenassistant.gemini.data.preferences.ApiConnectionState
import com.screenassistant.gemini.data.preferences.AssistantLanguage
import com.screenassistant.gemini.ui.theme.AmberContainer
import com.screenassistant.gemini.ui.theme.AmberWarning
import com.screenassistant.gemini.ui.theme.BrightCyan
import com.screenassistant.gemini.ui.theme.DeepCyanContainer
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.ElevatedSurface
import com.screenassistant.gemini.ui.theme.EmeraldActive
import com.screenassistant.gemini.ui.theme.EmeraldContainer
import com.screenassistant.gemini.ui.theme.FrostWhite
import com.screenassistant.gemini.ui.theme.MutedSlate
import com.screenassistant.gemini.ui.theme.ObsidianBlack
import com.screenassistant.gemini.ui.theme.RoseContainer
import com.screenassistant.gemini.ui.theme.RoseError
import com.screenassistant.gemini.ui.theme.SubtleBorder
import com.screenassistant.gemini.ui.theme.SurfaceCard
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onSaveApiKey: (String) -> Unit,
    onRemoveApiKey: () -> Unit,
    onTestApiConnection: () -> Unit,
    onSelectRestModel: (String) -> Unit,
    onSelectLiveModel: (String) -> Unit,
    onSetPreferLiveApi: (Boolean) -> Unit,
    onSetLanguage: (AssistantLanguage) -> Unit,
    onSetVoiceResponseEnabled: (Boolean) -> Unit,
    onSetVoiceOutputVolume: (Float) -> Unit,
    onSetSpeechSpeed: (Float) -> Unit,
    onSetDefaultMicMuted: (Boolean) -> Unit,
    onSetDefaultSpeakerMuted: (Boolean) -> Unit,
    onSetAutoCaptureOnOpen: (Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyDraft by rememberSaveable { mutableStateOf("") }
    var showApiKeyText by rememberSaveable { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmDeleteKey by remember { mutableStateOf(false) }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = ElevatedSurface,
            title = { Text("Clear all local history?", color = FrostWhite) },
            text = {
                Text(
                    "All ${state.savedConversationCount} locally stored conversations will be permanently erased.",
                    color = MutedSlate
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearHistory = false
                        onClearHistory()
                    }
                ) { Text("Clear History", color = RoseError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) {
                    Text("Cancel", color = FrostWhite)
                }
            }
        )
    }

    if (confirmDeleteKey) {
        AlertDialog(
            onDismissRequest = { confirmDeleteKey = false },
            containerColor = ElevatedSurface,
            title = { Text("Delete stored API key?", color = FrostWhite) },
            text = {
                Text(
                    "This removes your encrypted Gemini API key from this device. You can add a new key anytime.",
                    color = MutedSlate
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteKey = false
                        apiKeyDraft = ""
                        onRemoveApiKey()
                    }
                ) { Text("Delete Key", color = RoseError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteKey = false }) {
                    Text("Cancel", color = FrostWhite)
                }
            }
        )
    }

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
            item {
                Column {
                    Text(
                        text = stringResource(R.string.nav_settings),
                        style = MaterialTheme.typography.headlineMedium,
                        color = FrostWhite
                    )
                    Text(
                        text = "Firebase AI Logic (Gemini API), voice preferences & privacy",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
            }

            if (!state.feedbackMessage.isNullOrBlank()) {
                item {
                    Surface(
                        color = DeepCyanContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ElectricCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = state.feedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = BrightCyan,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // SECTION 1: GEMINI API CONFIGURATION (FIREBASE AI LOGIC + OPTIONAL PERSONAL KEY)
            item {
                SettingsSectionCard(
                    title = "Gemini API (Firebase AI Logic)",
                    icon = Icons.Rounded.AutoAwesome
                ) {
                    Surface(
                        color = EmeraldContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, EmeraldActive.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldActive,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Built-in Gemini API Active (No API Key Needed)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = EmeraldActive
                                )
                                Text(
                                    text = "Protected by Firebase App Check with automatic failover to gemini-3.5-flash-lite.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FrostWhite.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = onTestApiConnection,
                        enabled = !state.isTestingConnection,
                        shape = RoundedCornerShape(12.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = !state.isTestingConnection).copy(
                            brush = SolidColor(ElectricCyan.copy(alpha = 0.65f))
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrightCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_test_connection_button")
                    ) {
                        if (state.isTestingConnection) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing Gemini API Connection…")
                        } else {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Test Gemini API Connection")
                        }
                    }

                    // Connection Status Box
                    Spacer(modifier = Modifier.height(10.dp))
                    val connColor = when (state.settings.apiConnectionState) {
                        ApiConnectionState.CONNECTED -> EmeraldActive
                        ApiConnectionState.ERROR -> RoseError
                        ApiConnectionState.KEY_SAVED -> ElectricCyan
                        else -> MutedSlate
                    }
                    Surface(
                        color = when (state.settings.apiConnectionState) {
                            ApiConnectionState.CONNECTED -> EmeraldContainer
                            ApiConnectionState.ERROR -> RoseContainer
                            else -> SurfaceCard
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.settings.apiConnectionMessage.ifBlank {
                                "Firebase AI Logic ready • Tap Test Gemini API Connection to verify latency."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = connColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val restModels = state.availableModels.filter { it.supportsGenerateContent }
                    if (restModels.isNotEmpty()) {
                        Text(
                            text = "Firebase AI Logic Gemini Model",
                            style = MaterialTheme.typography.labelLarge,
                            color = FrostWhite
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ModelSelectorList(
                            models = restModels.take(6),
                            selectedId = state.settings.selectedModelId,
                            onSelect = onSelectRestModel
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = SubtleBorder.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = MutedSlate,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Optional: Personal API Key for Direct Live WebSocket",
                            style = MaterialTheme.typography.labelLarge,
                            color = FrostWhite
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Not required for normal voice or screen assistance. Only needed if you want direct bidirectional WebSocket audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    if (state.hasApiKey) {
                        Surface(
                            color = SurfaceCard,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = EmeraldActive,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Optional Key Stored (Android Keystore)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldActive
                                    )
                                    Text(
                                        text = state.maskedApiKey,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FrostWhite
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = {
                            Text(
                                text = if (state.hasApiKey) "Replace Optional API Key" else "Optional Personal API Key",
                                color = MutedSlate
                            )
                        },
                        placeholder = { Text("AIzaSy…", color = MutedSlate.copy(alpha = 0.6f)) },
                        singleLine = true,
                        visualTransformation = if (showApiKeyText) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showApiKeyText = !showApiKeyText },
                                modifier = Modifier.testTag("settings_api_key_visibility_toggle")
                            ) {
                                Icon(
                                    imageVector = if (showApiKeyText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKeyText) "Hide API key" else "Show API key",
                                    tint = ElectricCyan
                                )
                            }
                        },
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
                            .fillMaxWidth()
                            .testTag("settings_api_key_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                onSaveApiKey(apiKeyDraft)
                                apiKeyDraft = ""
                            },
                            enabled = apiKeyDraft.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = ObsidianBlack
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_save_api_key_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Key")
                        }

                        OutlinedButton(
                            onClick = { confirmDeleteKey = true },
                            enabled = state.hasApiKey,
                            shape = RoundedCornerShape(12.dp),
                            border = ButtonDefaults.outlinedButtonBorder(enabled = state.hasApiKey).copy(
                                brush = SolidColor(if (state.hasApiKey) RoseError.copy(alpha = 0.6f) else SubtleBorder)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_remove_api_key_button")
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Remove")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Optional Live API Preference
                    SettingsSwitchRow(
                        title = "Prefer Direct Live WebSocket (Requires Optional Key)",
                        subtitle = "Uses bidirectional WebSocket audio when a personal key is saved; otherwise uses built-in Firebase AI Logic.",
                        checked = state.settings.preferLiveApi,
                        onCheckedChange = onSetPreferLiveApi
                    )

                    val liveModels = state.availableModels.filter { it.supportsLiveBidi }
                    if (state.hasApiKey && liveModels.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Optional Live WebSocket Model",
                            style = MaterialTheme.typography.labelLarge,
                            color = FrostWhite
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ModelSelectorList(
                            models = liveModels,
                            selectedId = state.settings.selectedLiveModelId,
                            onSelect = onSelectLiveModel
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Security & Billing Warning Card (Mandatory Disclosure)
                    Surface(
                        color = AmberContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, AmberWarning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = AmberWarning,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.security_warning_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AmberWarning
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.security_warning_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFFDE68A)
                                )
                            }
                        }
                    }
                }
            }

            // SECTION 2: VOICE SETTINGS
            item {
                SettingsSectionCard(
                    title = "Voice Settings",
                    icon = Icons.Rounded.RecordVoiceOver
                ) {
                    Text(
                        text = "Conversation Language",
                        style = MaterialTheme.typography.labelLarge,
                        color = FrostWhite
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistantLanguage.entries.forEach { lang ->
                            val selected = state.settings.language == lang
                            FilterChip(
                                selected = selected,
                                onClick = { onSetLanguage(lang) },
                                label = { Text(lang.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DeepCyanContainer,
                                    selectedLabelColor = ElectricCyan,
                                    containerColor = SurfaceCard,
                                    labelColor = MutedSlate
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    selectedBorderColor = ElectricCyan,
                                    borderColor = SubtleBorder
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    SettingsSwitchRow(
                        title = "Voice Response (Spoken Replies)",
                        subtitle = "Speak Gemini replies aloud in addition to showing text.",
                        checked = state.settings.voiceResponseEnabled,
                        onCheckedChange = onSetVoiceResponseEnabled
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    SliderPreferenceRow(
                        title = "Voice Output Volume",
                        valueLabel = "${(state.settings.voiceOutputVolume * 100).toInt()}%",
                        value = state.settings.voiceOutputVolume,
                        valueRange = 0f..1f,
                        onValueChange = onSetVoiceOutputVolume
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    SliderPreferenceRow(
                        title = "Speech Speed (Fallback TTS)",
                        valueLabel = String.format(Locale.US, "%.2fx", state.settings.speechSpeed),
                        value = state.settings.speechSpeed,
                        valueRange = 0.6f..1.8f,
                        onValueChange = onSetSpeechSpeed
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsSwitchRow(
                        title = "Start with Microphone Muted",
                        subtitle = "Require manual unmute after opening the floating panel.",
                        checked = state.settings.defaultMicMuted,
                        onCheckedChange = onSetDefaultMicMuted
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSwitchRow(
                        title = "Start with Speaker Muted",
                        subtitle = "Receive silent text responses until speaker is unmuted.",
                        checked = state.settings.defaultSpeakerMuted,
                        onCheckedChange = onSetDefaultSpeakerMuted
                    )
                }
            }

            // SECTION 3: SCREEN & PERMISSIONS
            item {
                SettingsSectionCard(
                    title = "Screen & Permissions",
                    icon = Icons.Rounded.ScreenshotMonitor
                ) {
                    PermissionStatusRow(
                        icon = Icons.Rounded.Layers,
                        title = "Overlay Permission",
                        status = if (state.hasOverlayPermission) "Granted" else "Not Granted — Tap to grant",
                        granted = state.hasOverlayPermission,
                        onClick = onRequestOverlayPermission
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PermissionStatusRow(
                        icon = Icons.Rounded.Mic,
                        title = "Microphone Permission",
                        status = if (state.hasMicPermission) "Granted" else "Not Granted — Tap to grant",
                        granted = state.hasMicPermission,
                        onClick = onRequestMicPermission
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PermissionStatusRow(
                        icon = Icons.Rounded.ScreenshotMonitor,
                        title = "Screen Capture Session",
                        status = if (state.hasScreenCaptureSession) {
                            "Authorized for current assistant session"
                        } else {
                            "Requested explicitly via Android dialog when you tap the bubble"
                        },
                        granted = state.hasScreenCaptureSession,
                        onClick = {}
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsSwitchRow(
                        title = "Capture Screen on Bubble Tap",
                        subtitle = "Prompt for explicit MediaProjection capture when opening the floating panel. You can always use Refresh Screen manually.",
                        checked = state.settings.autoCaptureOnPanelOpen,
                        onCheckedChange = onSetAutoCaptureOnOpen
                    )
                }
            }

            // SECTION 4: PRIVACY SETTINGS
            item {
                SettingsSectionCard(
                    title = "Privacy & Local Storage",
                    icon = Icons.Rounded.Shield
                ) {
                    Text(
                        text = "All conversation history (${state.savedConversationCount} saved) is stored strictly on this device in a private Room SQLite database. Screenshots are held transiently in memory for your active question and are never saved to disk by default. Zero backend servers are used.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { confirmClearHistory = true },
                            enabled = state.savedConversationCount > 0,
                            shape = RoundedCornerShape(12.dp),
                            border = ButtonDefaults.outlinedButtonBorder(enabled = state.savedConversationCount > 0).copy(
                                brush = SolidColor(RoseError.copy(alpha = 0.55f))
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_clear_history_button")
                        ) {
                            Text("Clear History")
                        }

                        OutlinedButton(
                            onClick = { confirmDeleteKey = true },
                            enabled = state.hasApiKey,
                            shape = RoundedCornerShape(12.dp),
                            border = ButtonDefaults.outlinedButtonBorder(enabled = state.hasApiKey).copy(
                                brush = SolidColor(RoseError.copy(alpha = 0.55f))
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_privacy_delete_key_button")
                        ) {
                            Text("Delete API Key")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = FrostWhite
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun ModelSelectorList(
    models: List<GeminiModelInfo>,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        models.forEach { model ->
            val isSelected = model.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) DeepCyanContainer else SurfaceCard)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) ElectricCyan else SubtleBorder.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(11.dp)
                    )
                    .clickable { onSelect(model.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = model.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isSelected) BrightCyan else FrostWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = model.id,
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected model",
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = FrostWhite)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MutedSlate)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBlack,
                checkedTrackColor = ElectricCyan,
                uncheckedThumbColor = MutedSlate,
                uncheckedTrackColor = SurfaceCard
            )
        )
    }
}

@Composable
private fun SliderPreferenceRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = FrostWhite)
            Text(text = valueLabel, style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = ElectricCyan,
                activeTrackColor = ElectricCyan,
                inactiveTrackColor = SubtleBorder
            )
        )
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    status: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(SurfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) EmeraldActive else AmberWarning,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = FrostWhite)
            Text(text = status, style = MaterialTheme.typography.bodySmall, color = MutedSlate)
        }
    }
}
