package com.screenassistant.gemini.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.screenassistant.gemini.BuildConfig
import com.screenassistant.gemini.R
import com.screenassistant.gemini.ui.theme.BrightCyan
import com.screenassistant.gemini.ui.theme.DeepCyanContainer
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.ElevatedSurface
import com.screenassistant.gemini.ui.theme.FrostWhite
import com.screenassistant.gemini.ui.theme.MutedSlate
import com.screenassistant.gemini.ui.theme.ObsidianBlack
import com.screenassistant.gemini.ui.theme.SubtleBorder
import com.screenassistant.gemini.ui.theme.SurfaceCard

private enum class LegalDocument(val title: String, val body: String) {
    PRIVACY(
        title = "Privacy Policy",
        body = """
Gemini Screen Assistant is a personal-use, backend-less Android application.

1. Direct API Requests: All voice, text, and user-authorized screenshot requests are transmitted directly from your device to Google's official Gemini API endpoints (generativelanguage.googleapis.com) using your personal API key. No intermediary or third-party backend server is operated by this app.

2. Screen Capture Control: Screen capture via Android MediaProjection is never performed silently. You explicitly authorize screen capture via the Android system consent dialog, and new frames are only captured when you open the assistant or press Refresh Screen. Screenshots are held transiently in memory and are not stored on disk by default.

3. Local History & Key Storage: Conversation transcripts are stored strictly in a local Room database on your device. Your Gemini API key is encrypted with AES-256-GCM via Android Keystore and excluded from cloud backups. You can delete your history or API key at any time in Settings.
        """.trimIndent()
    ),
    TERMS(
        title = "Terms & Conditions",
        body = """
1. Personal Use & API Quotas: This application is provided for personal use and testing using your own Google AI Studio / Gemini API key. You are solely responsible for complying with Google's Gemini API Terms of Service, managing your quotas, and monitoring any associated cloud billing.

2. Client-Side Credential Risk: Because the app communicates directly with the Gemini API without a backend proxy, your API key resides on your mobile device (encrypted via Android Keystore). Do not share device backups or debug builds containing personal credentials.

3. Accuracy & Responsibility: AI-generated responses may occasionally be inaccurate or incomplete. Verify important medical, financial, legal, or security information independently.
        """.trimIndent()
    ),
    LICENSES(
        title = "Open-Source Licenses",
        body = """
This application is built with open-source libraries under Apache License 2.0 and SIL Open Font License 1.1:

• Kotlin Standard Library & Kotlinx Coroutines (Apache 2.0)
• AndroidX Jetpack Compose, Material 3, Navigation Compose, Lifecycle, Activity (Apache 2.0)
• AndroidX Room Database & Preferences DataStore (Apache 2.0)
• Square OkHttp & Okio (Apache 2.0)
• Google Fonts: Space Grotesk, Plus Jakarta Sans, JetBrains Mono (SIL OFL 1.1)
        """.trimIndent()
    )
}

@Composable
fun AboutScreen(
    modifier: Modifier = Modifier
) {
    var activeDocument by remember { mutableStateOf<LegalDocument?>(null) }

    activeDocument?.let { doc ->
        AlertDialog(
            onDismissRequest = { activeDocument = null },
            containerColor = ElevatedSurface,
            title = { Text(doc.title, color = FrostWhite) },
            text = {
                Text(
                    text = doc.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate
                )
            },
            confirmButton = {
                TextButton(onClick = { activeDocument = null }) {
                    Text("Close", color = ElectricCyan)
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.nav_about),
                    style = MaterialTheme.typography.headlineMedium,
                    color = FrostWhite
                )
            }

            // App Identity Card
            item {
                Surface(
                    color = ElevatedSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ElectricCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(SurfaceCard)
                                .border(1.5.dp, ElectricCyan.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_ai_bubble),
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier.size(48.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = FrostWhite
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = DeepCyanContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Version ${BuildConfig.VERSION_NAME} • ${BuildConfig.APPLICATION_ID}",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrightCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.about_description),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate
                        )
                    }
                }
            }

            // Developer Placeholder Info
            item {
                AboutInfoCard(
                    icon = Icons.Rounded.PersonOutline,
                    title = "Developer",
                    subtitle = stringResource(R.string.about_developer_placeholder),
                    detail = "100% Native Kotlin • Jetpack Compose • MediaProjection • Direct Gemini & Live API"
                )
            }

            // Legal & Open Source Rows
            item {
                AboutActionRow(
                    icon = Icons.Rounded.PrivacyTip,
                    title = "Privacy Policy",
                    subtitle = "Local-only storage, zero backend, explicit screen capture consent",
                    testTag = "about_privacy_policy",
                    onClick = { activeDocument = LegalDocument.PRIVACY }
                )
            }

            item {
                AboutActionRow(
                    icon = Icons.Rounded.Gavel,
                    title = "Terms & Conditions",
                    subtitle = "Personal API usage, billing quotas & client-side credential guidance",
                    testTag = "about_terms",
                    onClick = { activeDocument = LegalDocument.TERMS }
                )
            }

            item {
                AboutActionRow(
                    icon = Icons.Rounded.Code,
                    title = "Open-Source Licenses",
                    subtitle = "Kotlin, Jetpack Compose, Material 3, Room, DataStore, OkHttp & Fonts",
                    testTag = "about_licenses",
                    onClick = { activeDocument = LegalDocument.LICENSES }
                )
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun AboutInfoCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    detail: String
) {
    Surface(
        color = ElevatedSurface,
        shape = RoundedCornerShape(15.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.65f), RoundedCornerShape(15.dp))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleMedium, color = FrostWhite)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = BrightCyan)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MutedSlate)
            }
        }
    }
}

@Composable
private fun AboutActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = ElevatedSurface,
        shape = RoundedCornerShape(15.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SubtleBorder.copy(alpha = 0.65f), RoundedCornerShape(15.dp))
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, color = FrostWhite)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MutedSlate)
            }
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = "Read $title",
                tint = MutedSlate,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
