package com.example.calls

import android.content.Context
import com.example.data.local.ChatRepository
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.formatCallDuration
import com.example.security.CryptoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Android counterpart of callChatLog.ts.
 * Inserts a deduplicated call-log message inside the direct chat between caller and callee.
 */
class CallChatLogHelper(
    private val context: Context,
    private val chatRepo: ChatRepository
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)

    suspend fun appendCallLogOnce(
        callId: String,
        callerId: String,
        calleeId: String,
        callType: CallType,
        finalStatus: CallStatus,
        durationSec: Int
    ) = withContext(Dispatchers.IO) {
        val deterministicMsgId = "calllog_${callId}"
        val alreadyExists = dbHelper.readableDatabase.rawQuery(
            "SELECT 1 FROM messages WHERE id = ? LIMIT 1",
            arrayOf(deterministicMsgId)
        ).use { it.moveToFirst() }
        if (alreadyExists) return@withContext

        val conv = chatRepo.getOrCreateDirectConversation(callerId, calleeId).getOrNull() ?: return@withContext
        val kindLabel = if (callType == CallType.VIDEO) "Video Call" else "Audio Call"
        val text = when (finalStatus) {
            CallStatus.MISSED -> "Missed $kindLabel"
            CallStatus.REJECTED -> "Declined $kindLabel"
            CallStatus.CANCELLED -> "Cancelled $kindLabel"
            CallStatus.FAILED -> "Failed $kindLabel"
            else -> if (durationSec > 0) {
                "Outgoing $kindLabel · ${formatCallDuration(durationSec)}"
            } else {
                "Outgoing $kindLabel"
            }
        }
        val myBubble = chatRepo.getMyBubbleStyle(callerId)
        chatRepo.sendMessage(
            messageId = deterministicMsgId.ifBlank { CryptoUtils.generateId("calllog") },
            conversationId = conv.id,
            senderId = callerId,
            content = text,
            mediaType = "call_log",
            audioDurationSec = durationSec,
            bubbleStyle = myBubble
        )
    }
}
