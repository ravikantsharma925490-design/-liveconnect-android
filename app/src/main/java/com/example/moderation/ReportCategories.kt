package com.example.moderation

import androidx.compose.runtime.Immutable

enum class ReportSeverity(val wire: String, val label: String) {
    STANDARD("standard", "Standard"),
    HIGH("high", "High Priority"),
    CRITICAL("critical", "Zero Tolerance")
}

enum class ReportTargetType(val wire: String) {
    USER("user"),
    MESSAGE("message"),
    FAMILY("family")
}

object ReportSources {
    const val PROFILE = "profile"
    const val CHAT = "chat"
    const val SEARCH = "search"
    const val CALL = "call"
    const val FAMILY_CHAT = "family_chat"
    const val FAMILY_PROFILE = "family_profile"
}

@Immutable
data class ReportCategorySpec(
    val id: String,
    val label: String,
    val description: String,
    val severity: ReportSeverity,
    val suggestedRule: String
) {
    val isZeroTolerance: Boolean get() = severity == ReportSeverity.CRITICAL
}

/**
 * All 12 user, message & family report categories matching firestore.rules `isValidUserReport`.
 */
val USER_REPORT_CATEGORIES: List<ReportCategorySpec> = listOf(
    ReportCategorySpec(
        id = "spam",
        label = "Spam or Unwanted Messages",
        description = "Unsolicited promotions, bulk links, or repetitive junk.",
        severity = ReportSeverity.STANDARD,
        suggestedRule = "spam_unsolicited"
    ),
    ReportCategorySpec(
        id = "harassment",
        label = "Harassment or Bullying",
        description = "Abusive behavior, insults, intimidation, or repeated unwanted contact.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "harassment_bullying"
    ),
    ReportCategorySpec(
        id = "hate_speech",
        label = "Hate Speech or Discrimination",
        description = "Slurs, dehumanizing language, or attacks targeting protected groups.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "hate_speech"
    ),
    ReportCategorySpec(
        id = "nudity_sexual",
        label = "Nudity or Sexual Content",
        description = "Non-consensual or explicit sexual images, video, or text.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "nudity_explicit"
    ),
    ReportCategorySpec(
        id = "impersonation",
        label = "Fake Account or Impersonation",
        description = "Pretending to be another person, brand, or LiveConnect staff.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "impersonation"
    ),
    ReportCategorySpec(
        id = "scam_fraud",
        label = "Scam, Phishing, or Fraud",
        description = "Financial scams, fake giveaways, credential theft, or extortion.",
        severity = ReportSeverity.CRITICAL,
        suggestedRule = "financial_scam"
    ),
    ReportCategorySpec(
        id = "violence_threats",
        label = "Violence or Physical Threats",
        description = "Credible threats of physical harm, self-harm, or extremism.",
        severity = ReportSeverity.CRITICAL,
        suggestedRule = "credible_threats"
    ),
    ReportCategorySpec(
        id = "child_safety",
        label = "Child Safety Concern",
        description = "Any content or conduct exploiting or endangering minors.",
        severity = ReportSeverity.CRITICAL,
        suggestedRule = "child_safety"
    ),
    ReportCategorySpec(
        id = "underage",
        label = "Underage User",
        description = "Account appears to belong to someone under 18 years old.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "community_guidelines"
    ),
    ReportCategorySpec(
        id = "privacy_violation",
        label = "Privacy Violation / Doxxing",
        description = "Sharing private phone numbers, addresses, or intimate data without consent.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "community_guidelines"
    ),
    ReportCategorySpec(
        id = "abusive_calls",
        label = "Abusive Audio or Video Calls",
        description = "Harassment, inappropriate exposure, or abuse during calls.",
        severity = ReportSeverity.HIGH,
        suggestedRule = "harassment_bullying"
    ),
    ReportCategorySpec(
        id = "other",
        label = "Other Policy Violation",
        description = "Another safety or Community Guidelines concern not listed above.",
        severity = ReportSeverity.STANDARD,
        suggestedRule = "community_guidelines"
    )
)

fun findReportCategorySpec(id: String): ReportCategorySpec =
    USER_REPORT_CATEGORIES.firstOrNull { it.id == id } ?: USER_REPORT_CATEGORIES.last()

@Immutable
data class ReportContext(
    val targetType: ReportTargetType = ReportTargetType.USER,
    val source: String = ReportSources.PROFILE,
    val conversationId: String? = null,
    val familyId: String? = null,
    val familyName: String? = null,
    val reportedMessageId: String? = null,
    val reportedMessagePreview: String? = null,
    val reportedMessageContent: String? = null,
    val reportedMessageMediaUrl: String? = null,
    val reportedMessageTimestamp: String? = null,
    val alreadyBlocked: Boolean = false
)

@Immutable
data class ReportSubmissionResult(
    val reportId: String,
    val wasBlocked: Boolean = false,
    val isDuplicate: Boolean = false,
    val message: String = "Report submitted"
)
