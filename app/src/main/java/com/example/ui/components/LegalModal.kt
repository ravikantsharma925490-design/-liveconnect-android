package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

enum class LegalDocType {
    PrivacyPolicy,
    Terms
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalModal(
    docType: LegalDocType,
    onDismiss: () -> Unit
) {
    val isPrivacy = docType == LegalDocType.PrivacyPolicy
    val sections = if (isPrivacy) {
        listOf(
            "1. Account Data" to "We store your email address, unique @username, display name, bio, country, gender, and optional avatar photo so your account works across devices.",
            "2. Phone Number Privacy" to "Your phone number is mandatory to help prevent duplicate accounts (1 account per number) and enable optional friend matching later. It is HMAC-SHA256 hashed for claims and NEVER displayed to other users.",
            "3. Contacts & Discovery" to "Contact access is requested only when you choose to find friends. Phone matching uses hashed values rather than exposing your raw contact list.",
            "4. Location" to "Location is optional and controlled by the 'Use my location' Privacy toggle. You can disable it at any time.",
            "5. Age Policy (18+)" to "LiveConnect is strictly for adults aged 18 and older. Your age is verified during onboarding and is NEVER shown on your public profile.",
            "6. Media & Calls" to "Profile photos and future media are stored securely via Cloudinary. Audio and video calls use direct 1-to-1 WebRTC peer connections with backend signaling.",
            "7. Security Data" to "Passwords are stored only as salted PBKDF2/scrypt hashes. Backup codes are stored as HMAC-SHA256 hashes. TOTP authenticator secrets are encrypted with AES-256-GCM. We keep active session metadata and security alerts so you can audit and revoke devices.",
            "8. Account Deletion" to "When you delete your account, we immediately deactivate it and schedule permanent removal after a 30-day recovery period."
        )
    } else {
        listOf(
            "1. Eligibility (18+)" to "By creating a LiveConnect account, you confirm that you are at least 18 years old and legally allowed to use messaging and calling services.",
            "2. One Account Per Phone Number" to "Each phone number may only be claimed by one active account to reduce spam and abuse.",
            "3. Acceptable Conduct" to "You agree not to send spam, harassment, hate speech, threats, impersonation, scams, illegal content, or abusive calls. Violations may result in warnings, restrictions, suspension, or permanent bans.",
            "4. Account Security" to "You are responsible for keeping your password, passkeys, authenticator app, and single-use backup codes secure.",
            "5. Privacy & Reporting" to "Use the in-app Report a Problem tool for technical issues and reporting tools for safety concerns. Accounts may appeal moderation decisions.",
            "6. Termination & Deletion" to "You may request account deletion at any time inside Settings. Deactivated accounts remain recoverable for 30 days before permanent removal."
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPrivacy) "Privacy Policy" else "Terms & Conditions",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                sections.forEach { (heading, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}
