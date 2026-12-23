package com.example.ui.legal

data class LegalGridCard(
    val title: String,
    val body: String
)

enum class LegalCalloutKind {
    NONE,
    PROHIBITED_GRID,
    EMERGENCY_NOTICE,
    CONTACT_TERMS,
    PRIVACY_COLLECT_GRID,
    ENCRYPTION_NOTICE,
    DELETION_STEPS,
    THIRD_PARTY_PROVIDERS,
    CONTACT_PRIVACY
}

data class FullLegalSection(
    val number: Int,
    val id: String,
    val title: String,
    val paragraphs: List<String>,
    val bullets: List<String> = emptyList(),
    val calloutKind: LegalCalloutKind = LegalCalloutKind.NONE,
    val gridCards: List<LegalGridCard> = emptyList()
)

object LegalDocumentData {
    val TERMS_SECTIONS: List<FullLegalSection> = listOf(
        FullLegalSection(
            1, "introduction", "Introduction",
            listOf(
                "Welcome to ${LegalConfig.APP_NAME}. These Terms of Use govern your access to and use of the ${LegalConfig.APP_NAME} Android application, web services, real-time messaging, voice and video calling, and Family Groups.",
                "By creating an account, signing in with Google, or continuing to use ${LegalConfig.APP_NAME}, you enter a binding legal agreement with ${LegalConfig.APP_NAME}. If you do not agree with these Terms, please discontinue use immediately."
            )
        ),
        FullLegalSection(
            2, "eligibility", "Eligibility (18+ Only)",
            listOf(
                "${LegalConfig.APP_NAME} is strictly intended for adults aged 18 years and older. Individuals under the age of 18 are prohibited from registering or accessing the platform.",
                "By signing up, you represent and warrant that you are at least 18 years old and legally eligible to enter this agreement in your jurisdiction. Accounts discovered to belong to minors are immediately suspended and purged."
            )
        ),
        FullLegalSection(
            3, "registration", "Account Registration & Security",
            listOf(
                "To create an account you must provide an authentic email address verified with a 6-digit OTP expiring in 10 minutes, choose a unique @username, supply a private phone number, and confirm you are 18 or older.",
                "Unified sign-in supports Email, @username, Phone, or Google Sign-In alongside two-step authenticator protection, passkeys, and single-use backup codes."
            ),
            bullets = listOf(
                "One account per verified phone number to prevent spam and duplicate abuse accounts.",
                "Password resets send a single-use, time-limited verification link to your registered email.",
                "Private accounts require manual approval of follow requests before sharing followers or interactions.",
                "Mutual follow is required before sending 1-to-1 direct messages or initiating audio/video calls."
            )
        ),
        FullLegalSection(
            4, "responsibilities", "User Responsibilities",
            listOf(
                "You are solely responsible for all activity occurring under your account, maintaining confidentiality of your password, authenticator app, passkeys, and backup codes, and promptly revoking unrecognized devices from Settings → Security.",
                "You must supply a compatible Android or web device, reliable internet connectivity, and lawful use at all times."
            )
        ),
        FullLegalSection(
            5, "acceptable-use", "Acceptable Use",
            listOf("You agree to use ${LegalConfig.APP_NAME} solely for lawful personal communication."),
            bullets = listOf(
                "No bulk automated messaging, unsolicited promotions, or commercial spam campaigns.",
                "No scraping, harvesting user profiles, reverse-engineering APIs, or bypassing security controls.",
                "No denial-of-service attempts, rate-limit circumvention, or probing backend infrastructure."
            )
        ),
        FullLegalSection(
            6, "messaging-rules", "Messaging Rules",
            listOf("Direct chats and group threads must remain safe and respectful."),
            bullets = listOf(
                "Zero phishing links, credential harvesting, malicious files, or harmful payloads.",
                "No targeted harassment, repeated unwanted contact after a block/decline, or doxxing.",
                "No non-consensual sexually explicit content, hate speech, or graphic violence."
            )
        ),
        FullLegalSection(
            7, "audio-calling", "Audio Calling Rules",
            listOf("1-to-1 voice calls allow high-definition real-time conversation between mutually connected users."),
            bullets = listOf(
                "Obtain explicit consent from the other participant before recording any conversation via external tools.",
                "Do not engage in call bombing, silent nuisance ringing, or automated calling.",
                "Maintain respectful voice conduct; abusive callers may be blocked and reported immediately."
            )
        ),
        FullLegalSection(
            8, "video-calling", "Video Calling Rules",
            listOf("1-to-1 video calls connect participants over peer-to-peer WebRTC streams."),
            bullets = listOf(
                "Zero nudity, sexually explicit visuals, or inappropriate exposure on camera.",
                "Strictly no depictions of violence, weapons, self-harm, or illegal activity.",
                "Never screenshot or record another participant's video feed without their clear consent."
            )
        ),
        FullLegalSection(
            9, "prohibited-content", "Prohibited Content & Behavior",
            listOf("The following four categories are strictly prohibited and subject to immediate enforcement, permanent termination, and legal reporting where required:"),
            calloutKind = LegalCalloutKind.PROHIBITED_GRID,
            gridCards = listOf(
                LegalGridCard("Harassment & Abuse", "Bullying, threats of violence, hate speech, doxxing, or child safety concerns (Zero Tolerance)."),
                LegalGridCard("Impersonation & Deception", "Fake profiles, unauthorized celebrity/staff impersonation, or forged verification badges."),
                LegalGridCard("Scams & Fraud", "Financial fraud, crypto/advance-fee schemes, phishing links, or stealing credentials."),
                LegalGridCard("System Interference", "Exploits, botnets, API flooding, spam automation, or malware distribution.")
            )
        ),
        FullLegalSection(
            10, "user-content", "User Content & Profile Data",
            listOf(
                "You retain full ownership of your profile photo, display name, bio, messages, voice notes, and shared media.",
                "By transmitting content on ${LegalConfig.APP_NAME}, you grant us a limited, non-exclusive, revocable license strictly to store, process, scan for abuse reports, and deliver that content to your chosen recipients or Family members."
            )
        ),
        FullLegalSection(
            11, "suspension", "Account Suspension & Termination",
            listOf(
                "Accounts that violate these Terms receive progressive or immediate moderation actions ranging from warnings and messaging restrictions to temporary suspension or permanent bans.",
                "We may suspend or terminate access following substantiated user/message/call reports, CSAM or severe safety risks, or lawful government requests. Users may submit appeals through Settings → Account Status & Strikes."
            )
        ),
        FullLegalSection(
            12, "intellectual-property", "Intellectual Property",
            listOf(
                "All trademarks, logos, ${LegalConfig.APP_NAME} branding, UI layouts, themes, bubble designs, and source code remain the exclusive intellectual property of ${LegalConfig.APP_NAME} and its licensors."
            )
        ),
        FullLegalSection(
            13, "third-party-services", "Third-Party Services",
            listOf("${LegalConfig.APP_NAME} integrates trusted infrastructure providers to deliver reliability and security:"),
            bullets = listOf(
                "Firebase Authentication & Cloud Firestore for identity verification and real-time sync.",
                "Hosted Express/Node backend APIs and encrypted local/server SQLite stores.",
                "Cloudinary for compressed profile photos and media delivery.",
                "SMTP transactional email providers for 10-minute OTP codes, security alerts, and password resets.",
                "Peer-to-peer WebRTC media transport and Google AdMob for post-call interstitial ads."
            )
        ),
        FullLegalSection(
            14, "advertising", "Advertising",
            listOf(
                "To keep core communication free, ${LegalConfig.APP_NAME} displays post-call ads solely on the \"Call ended\" summary screen (via Google AdMob).",
                "Ads never interrupt active audio/video calls, private chats, login screens, or security settings. We never share your private chats, profile data, age, or phone number with advertisers. You may report inappropriate ads via the Help Center or email ${LegalConfig.SUPPORT_EMAIL}."
            )
        ),
        FullLegalSection(
            15, "availability", "Service Availability & Modifications",
            listOf(
                "${LegalConfig.APP_NAME} is provided without any uptime SLA or uninterrupted availability guarantee. We reserve the right to enable maintenance mode, modify features, adjust media limits, or discontinue parts of the service with reasonable notice."
            )
        ),
        FullLegalSection(
            16, "disclaimers", "Disclaimer of Warranties",
            listOf(
                "THE SERVICE IS PROVIDED ON AN \"AS IS\" AND \"AS AVAILABLE\" BASIS WITHOUT WARRANTIES OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE, OR NON-INFRINGEMENT."
            ),
            calloutKind = LegalCalloutKind.EMERGENCY_NOTICE
        ),
        FullLegalSection(
            17, "liability", "Limitation of Liability",
            listOf(
                "To the maximum extent permitted by applicable law, ${LegalConfig.APP_NAME} and its operators shall not be liable for indirect, incidental, special, consequential, or punitive damages, loss of data, or unauthorized access resulting from compromised user credentials."
            )
        ),
        FullLegalSection(
            18, "account-deletion", "Account Deletion & Termination by User",
            listOf("You may terminate this agreement and delete your account at any time through any of the following paths:"),
            bullets = listOf(
                "In-App: Settings → Delete Account → type DELETE → complete Step-Up verification.",
                "Web Deletion Portal: Visit /app/help/delete-account for guided self-service or fallback submission.",
                "Help Center: Settings → Help Center → Support Tickets (manual requests processed in 24–48 hours).",
                "Deactivated accounts are recoverable for 30 days before permanent removal of profile, sessions, and links."
            )
        ),
        FullLegalSection(
            19, "changes", "Changes to Terms of Use",
            listOf(
                "We may update these Terms periodically to reflect new features, legal requirements, or safety policies. Material updates change the Last Updated date and are announced inside the app; continued use constitutes acceptance."
            )
        ),
        FullLegalSection(
            20, "family-groups", "Family Group Rules",
            listOf("Family Groups provide dedicated private spaces for large trusted circles subject to strict safeguards:"),
            bullets = listOf(
                "Capacity & Roles: Up to 5,000 members with 1 Owner and designated Admins. If an Owner is banned or deleted, ownership transfers automatically to the longest-standing Admin or member.",
                "Invite Limits: Maximum 10 recipients per invite dispatch and 50 total invites per user per day.",
                "Privacy Boundary: Forwarding messages outside a Family chat is restricted to protect group privacy.",
                "Moderation & Rejoin Blocks: Removed members are blocked from rejoining via invite links until explicitly approved by an Owner/Admin.",
                "Calling Disabled: Audio and video calling are disabled inside Family Groups (1-to-1 mutual calls remain available).",
                "Conduct: All community guidelines apply inside Family Groups, including anonymous message reporting."
            )
        ),
        FullLegalSection(
            21, "contact-us", "Contact Us & Inquiries",
            listOf(
                "For legal notices, safety escalations, advertising concerns, or general terms questions, contact ${LegalConfig.APP_NAME} Support at ${LegalConfig.SUPPORT_EMAIL}."
            ),
            calloutKind = LegalCalloutKind.CONTACT_TERMS
        )
    )

    val PRIVACY_SECTIONS: List<FullLegalSection> = listOf(
        FullLegalSection(
            1, "privacy-intro", "Introduction",
            listOf(
                "${LegalConfig.APP_NAME} respects your privacy and builds security defaults into every layer of the app. This Privacy Policy explains what information we collect, why we process it, how long we retain it, and how you control it."
            )
        ),
        FullLegalSection(
            2, "info-collected", "Information We Collect",
            listOf("We collect only the minimum data needed to operate messaging, calling, friend discovery, and safety enforcement:"),
            calloutKind = LegalCalloutKind.PRIVACY_COLLECT_GRID,
            gridCards = listOf(
                LegalGridCard("Account & Profile Info", "Email address, @username, display name, bio, gender, country, optional avatar, private 18+ age verification, and HMAC-hashed phone number."),
                LegalGridCard("Approximate City & Contact Matching", "Coarse offline IP GeoIP or optional GPS city/region (raw GPS coordinates are NEVER stored). Device contacts are hashed in-memory via HMAC-SHA256—your contact list is NEVER stored or exposed."),
                LegalGridCard("Messages & Communications", "Direct chats, Family Group messages, reactions, pinned IDs, read receipts, and uploaded images/voice/documents."),
                LegalGridCard("Calls, Notifications & Diagnostics", "Call logs/timestamps/durations, notification delivery tokens, active device metadata, and security alerts.")
            )
        ),
        FullLegalSection(
            3, "how-we-use", "How We Use Information",
            listOf("We process your information exclusively for legitimate platform operations:"),
            bullets = listOf(
                "Delivering real-time direct chats, Family Groups, and peer-to-peer WebRTC voice/video calls.",
                "Verifying sign-up 6-digit email OTPs, passkeys, 2-Step TOTP, and one-time password resets.",
                "Powering Find Friends suggestions, private follow approvals, and mutual-follow call gating.",
                "Displaying accurate online/last-seen presence, recent call history, and push/in-app notifications.",
                "Detecting abuse, preventing duplicate phone accounts, enforcing bans, and diagnosing crashes."
            )
        ),
        FullLegalSection(
            4, "messages-and-calls", "Messages & Calls",
            listOf(
                "All network traffic between your device, Firebase, and backend servers is encrypted in transit using HTTPS/TLS and protected by strict Firestore security rules and token validation.",
                "Live audio and video calls stream peer-to-peer via WebRTC using DTLS/SRTP media encryption and are NEVER recorded or stored on our servers."
            ),
            calloutKind = LegalCalloutKind.ENCRYPTION_NOTICE
        ),
        FullLegalSection(
            5, "camera-mic", "Camera & Microphone Permissions",
            listOf(
                "On web browsers (${LegalConfig.APP_NAME} calls navigator.mediaDevices.getUserMedia) and native Android (CameraX & AudioRecord), camera and microphone permissions are requested explicitly before access.",
                "Hardware sensors are activated strictly during an active call, voice note recording, QR scan, or your manual Settings → Device Permissions test, and you can mute audio or disable camera anytime."
            )
        ),
        FullLegalSection(
            6, "data-storage", "Data Storage",
            listOf(
                "Data is hosted securely across Google Cloud Firestore (named database), backend SQLite persistence, and Cloudinary for media optimization.",
                "Sign-up and verification OTPs expire within 10 minutes and are persisted only as one-way HMAC-SHA256 hashes. No backend secrets or admin credentials are ever bundled in client apps."
            )
        ),
        FullLegalSection(
            7, "data-sharing", "Data Sharing",
            listOf("We NEVER sell, rent, or trade your personal data, phone number, email, or chat history. Data is shared strictly in three limited contexts:"),
            bullets = listOf(
                "Interacting Users: Your public profile, messages sent to recipients, and online status (respecting your Privacy settings).",
                "Essential Providers: Cloud infrastructure, Cloudinary media hosting, SMTP email dispatch, and Google AdMob (post-call only).",
                "Legal & Safety Compliance: When compelled by valid legal process or to protect against imminent harm or CSAM."
            )
        ),
        FullLegalSection(
            8, "data-security", "Data Security",
            listOf("Multiple defense-in-depth protections safeguard your account:"),
            bullets = listOf(
                "HTTPS/TLS transport encryption and Firebase ID token / JWT session verification on API calls.",
                "Firestore Security Rules enforcing role-based staff isolation and per-user data ownership.",
                "Salted PBKDF2/scrypt password hashes, AES-256-GCM encrypted TOTP secrets, and HMAC-SHA256 backup codes.",
                "Rate-limited, attempt-capped HMAC-SHA256 OTP challenges and 15-minute lockout protection."
            )
        ),
        FullLegalSection(
            9, "data-retention", "Data Retention",
            listOf(
                "We retain profile and conversation records only for as long as your account remains active or as necessary to resolve safety appeals and enforce bans. Upon completed account deletion, personal identifiers are permanently removed or anonymized."
            )
        ),
        FullLegalSection(
            10, "privacy-deletion", "Account & Data Deletion",
            listOf("You hold full control to permanently delete your ${LegalConfig.APP_NAME} account and associated personal data:"),
            calloutKind = LegalCalloutKind.DELETION_STEPS
        ),
        FullLegalSection(
            11, "user-rights", "User Rights",
            listOf("Depending on your region, you have the right to exercise the following controls directly in Settings or via Support:"),
            bullets = listOf(
                "Right to Access: Export your structured JSON account data in Settings → Account Status & Strikes.",
                "Right to Rectification: Update display name, @username, bio, country, or privacy toggles anytime.",
                "Right to Erasure: Initiate immediate deactivation and 30-day scheduled permanent deletion.",
                "Right to Inquire: Contact support with questions about how your data is handled."
            )
        ),
        FullLegalSection(
            12, "age-children", "Age Requirement (18+ Only) & Children's Privacy",
            listOf(
                "${LegalConfig.APP_NAME} does not knowingly collect personal information from anyone under 18 years old. Your age is verified during signup/onboarding and kept strictly private. If you believe an underage individual is using the service, report the account immediately for prompt removal."
            )
        ),
        FullLegalSection(
            13, "cookies-storage", "Cookies & Local Storage",
            listOf(
                "On Android and web clients, local storage / SharedPreferences / DataStore save your session token, dark/light theme choice, language selection, call ringtone preferences, and per-chat auto-translation settings.",
                "When Google AdMob displays a post-call ad, AdMob SDKs or web cookies may access device advertising identifiers in accordance with Google's ad personalization settings."
            )
        ),
        FullLegalSection(
            14, "privacy-third-party", "Third-Party Services",
            listOf("Key third-party processors powering ${LegalConfig.APP_NAME}:"),
            calloutKind = LegalCalloutKind.THIRD_PARTY_PROVIDERS,
            gridCards = listOf(
                LegalGridCard("Firebase Auth, Firestore & SQLite", "Authentication, real-time messaging/presence state, security rules, and structured session storage."),
                LegalGridCard("Cloudinary & SMTP Email", "Media resizing/hosting for avatars/photos/voice and delivery of 10-minute verification OTPs."),
                LegalGridCard("WebRTC P2P Streaming", "Encrypted direct audio/video calling without server-side call recording."),
                LegalGridCard("Google AdMob", "Post-call interstitial advertising using device identifiers with zero access to chats, calls, or phone numbers.")
            )
        ),
        FullLegalSection(
            15, "privacy-advertising", "Advertising",
            listOf(
                "Interstitial ads appear ONLY on the \"Call ended\" screen—never during active calls, direct chats, Family Groups, login/signup flows, Settings, or security screens.",
                "No chat content, voice/video streams, phone numbers, ages, or private profile fields are shared with ad networks. Use the Report Ad option in Help Center for problematic creatives."
            )
        ),
        FullLegalSection(
            16, "privacy-changes", "Changes to this Privacy Policy",
            listOf(
                "We may revise this Privacy Policy to reflect technical updates or regulatory guidance. The Effective Date and Last Updated badge at the top of this page indicate when revisions took effect."
            )
        ),
        FullLegalSection(
            17, "family-privacy", "Family Groups Privacy",
            listOf("Family Groups include specialized privacy protections for large communities up to 5,000 members:"),
            bullets = listOf(
                "Single Shared Storage: Messages exist once inside the Family message store for authorized current members.",
                "Large-Group (>50 Members) Safeguard: When a Family exceeds 50 members, individual online dots, last-seen timestamps, live typing indicators, and detailed per-member viewer lists are hidden, retaining only aggregate seen counts.",
                "Anonymous Reporting: Reporting a Family message captures a moderation context snapshot without revealing the reporter's identity to the sender.",
                "Clear vs Delete: Clearing chat hides messages only for you; deleting a message shows a safe role-attributed tombstone when removed by an owner, admin, or sender."
            )
        ),
        FullLegalSection(
            18, "privacy-contact", "Contact Us & Support",
            listOf(
                "Questions about this Privacy Policy, data exports, or deletion requests? Reach our Privacy & Safety team at ${LegalConfig.SUPPORT_EMAIL}."
            ),
            calloutKind = LegalCalloutKind.CONTACT_PRIVACY
        )
    )
}
