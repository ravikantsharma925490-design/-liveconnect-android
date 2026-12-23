package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.legal.LegalConfig
import com.example.ui.legal.PrivacyPolicyScreen
import com.example.ui.legal.TermsConditionsScreen
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess

enum class LegalDocType {
    PrivacyPolicy,
    Terms
}

private data class LegalSummarySection(
    val number: Int,
    val title: String,
    val body: String
)

private val TERMS_SUMMARY_SECTIONS = listOf(
    LegalSummarySection(
        1,
        "Account Registration, OTP & Login Security",
        "Sign up requires a 6-digit email OTP verification code (expiring in 10 minutes) and full profile completion. Log in seamlessly with Gmail, password, or @username, reset passwords via secure single-use email links, and maintain at most one active account per phone number."
    ),
    LegalSummarySection(
        2,
        "Messaging, Mutual-Follow Calls & Family Groups",
        "Direct messages and 1-to-1 HD voice and video calls require mutual follow or approved private follow requests. Customize public/private visibility, discover friends via city or Find Friends matching, and join Family groups supporting up to 5,000 members."
    ),
    LegalSummarySection(
        3,
        "Community Guidelines & Zero Tolerance",
        "LiveConnect enforces zero tolerance for harassment, hate speech, non-consensual nudity, child sexual abuse material (CSAM), financial scams, impersonation, and automated spam. Violations lead to content removal, strikes, suspension, or permanent bans."
    ),
    LegalSummarySection(
        4,
        "Infrastructure, Media & Third-Party Services",
        "Accounts and messaging operate over Firebase Auth/Firestore and hosted backend APIs, media uploads are processed through Cloudinary, OTP & security emails use SMTP, real-time calls run over peer-to-peer WebRTC, and Google AdMob displays post-call ads without receiving chat or profile data."
    ),
    LegalSummarySection(
        5,
        "Account & Data Deletion",
        "Delete your account anytime inside Settings → Delete Account or submit an account deletion support request in Help Center. Deactivated accounts enter a 30-day recovery window before permanent removal."
    )
)

private val PRIVACY_SUMMARY_SECTIONS = listOf(
    LegalSummarySection(
        1,
        "Information We Collect & Keep Private",
        "We store your email address, salted PBKDF2/scrypt password hash or Google sign-in token, profile details, private 18+ age verification (never displayed publicly), and HMAC-SHA256 hashed phone number."
    ),
    LegalSummarySection(
        2,
        "Sign-Up OTP, Password Resets & Location",
        "Verification codes expire in 10 minutes and are stored only as HMAC-SHA256 hashes alongside one-time password reset tokens. Nearby discovery uses coarse IP GeoIP or optional city-level coordinates—exact street addresses and raw GPS history are never stored."
    ),
    LegalSummarySection(
        3,
        "Messages, Media & Unrecorded WebRTC Calls",
        "All client-server traffic is encrypted in transit with HTTPS/TLS, enforced by strict Firestore security rules, with attachments routed via Cloudinary. Peer-to-peer voice and video calls use DTLS/SRTP encryption and are never recorded or archived."
    ),
    LegalSummarySection(
        4,
        "Advertising, Controls & Permanent Deletion",
        "Post-call ads served via Google AdMob may use cookies or device advertising identifiers, while chat messages, calls, phone numbers, and private profile details are never shared. You control Private Account, Find Friends visibility, blocking, reporting, and permanent deletion."
    )
)

@Composable
fun LegalModal(
    docType: LegalDocType,
    onDismiss: () -> Unit,
    onAgreeAndContinue: (() -> Unit)? = null,
    onOpenFullTerms: (() -> Unit)? = null,
    onOpenFullPrivacy: (() -> Unit)? = null,
    onContactSupport: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var activeTab by remember(docType) { mutableStateOf(docType) }
    var inModalFullDoc by remember { mutableStateOf<LegalDocType?>(null) }

    BackHandler {
        if (inModalFullDoc != null) inModalFullDoc = null else onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 580.dp)
                .fillMaxHeight(0.88f)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                .testTag("legal_modal")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Gavel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Legal & Safety",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Updated ${LegalConfig.LAST_UPDATED}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "18+ Platform",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("legal_modal_close")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close Legal & Safety")
                    }
                }

                // 2-Tab Switcher
                val selectedIdx = if (activeTab == LegalDocType.Terms) 0 else 1
                PrimaryTabRow(selectedTabIndex = selectedIdx) {
                    Tab(
                        selected = activeTab == LegalDocType.Terms,
                        onClick = { activeTab = LegalDocType.Terms },
                        text = { Text("Terms of Use", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("legal_tab_terms")
                    )
                    Tab(
                        selected = activeTab == LegalDocType.PrivacyPolicy,
                        onClick = { activeTab = LegalDocType.PrivacyPolicy },
                        text = { Text("Privacy Policy", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("legal_tab_privacy")
                    )
                }

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val isTerms = activeTab == LegalDocType.Terms
                    // Highlight banner
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                (if (isTerms) StatusInfo else StatusSuccess).copy(alpha = 0.45f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            (if (isTerms) StatusInfo else StatusSuccess).copy(alpha = 0.14f),
                                            MaterialTheme.colorScheme.surfaceContainer
                                        )
                                    )
                                )
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isTerms) Icons.Outlined.VerifiedUser else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (isTerms) StatusInfo else StatusSuccess,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (isTerms) {
                                    "By creating or using a ${LegalConfig.APP_NAME} account via Email + Password or Google Sign-In, you confirm you are at least 18 years old and accept these Terms."
                                } else {
                                    "${LegalConfig.APP_NAME} never sells, rents, or trades your personal identity, phone number, email address, or private chat history."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    val sections = if (isTerms) TERMS_SUMMARY_SECTIONS else PRIVACY_SUMMARY_SECTIONS
                    sections.forEach { sec ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${sec.number}. ${sec.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = sec.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Footer links row
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { LegalConfig.openSupportEmail(context) }
                                    .padding(horizontal = 6.dp, vertical = 10.dp)
                                    .testTag("legal_support_email_link"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Email,
                                    contentDescription = "Email support",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = LegalConfig.SUPPORT_EMAIL,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (onOpenFullTerms != null) {
                                            onOpenFullTerms()
                                        } else {
                                            inModalFullDoc = LegalDocType.Terms
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("legal_open_full_terms")
                                ) {
                                    Text("Full Terms", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (onOpenFullPrivacy != null) {
                                            onOpenFullPrivacy()
                                        } else {
                                            inModalFullDoc = LegalDocType.PrivacyPolicy
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("legal_open_full_privacy")
                                ) {
                                    Text("Full Privacy", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            LegalConfig.openExternalUrl(context, LegalConfig.termsUrl(context))
                                        }
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = "Open external terms",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "/terms on web",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            LegalConfig.openExternalUrl(context, LegalConfig.privacyUrl(context))
                                        }
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = "Open external privacy",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "/privacy on web",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (onAgreeAndContinue != null) {
                        Button(
                            onClick = onAgreeAndContinue,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("legal_modal_agree_button")
                        ) {
                            Text("Agree & Continue")
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("legal_modal_done_button")
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }

    when (inModalFullDoc) {
        LegalDocType.Terms -> Dialog(
            onDismissRequest = { inModalFullDoc = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            TermsConditionsScreen(
                onBack = { inModalFullDoc = null },
                onContactSupport = onContactSupport
            )
        }
        LegalDocType.PrivacyPolicy -> Dialog(
            onDismissRequest = { inModalFullDoc = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            PrivacyPolicyScreen(
                onBack = { inModalFullDoc = null },
                onContactSupport = onContactSupport
            )
        }
        null -> Unit
    }
}
