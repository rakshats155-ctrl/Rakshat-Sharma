package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class DirectoryProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val avatarColorHex: String = "#0B7A6B",
    val photoUrl: String = "",
    val statusText: String = "Hey there! I'm on Vesper.",
    val discoverable: Boolean = true,
    val online: Boolean = true,
    @ServerTimestamp val lastSeen: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val type: String = "direct",
    val title: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberPhotos: Map<String, String> = emptyMap(),
    val lastMessageText: String = "",
    val lastMessageType: String = "none",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val unreadBy: List<String> = emptyList(),
    val typingUids: List<String> = emptyList(),
    val pinnedBy: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun displayTitleFor(currentUid: String): String {
        if (type == "group" && title.isNotBlank()) return title
        val peerUid = memberUids.firstOrNull { it != currentUid } ?: currentUid
        return memberNames[peerUid]?.takeIf { it.isNotBlank() }
            ?: if (peerUid == currentUid) "Saved Messages" else "Vesper User"
    }

    fun peerUidFor(currentUid: String): String? =
        if (type == "direct") memberUids.firstOrNull { it != currentUid } else null

    fun peerPhotoFor(currentUid: String): String {
        val peerUid = peerUidFor(currentUid) ?: return ""
        return memberPhotos[peerUid].orEmpty()
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val type: String = "text",
    val text: String = "",
    val replyToId: String = "",
    val replyToText: String = "",
    val replyToSender: String = "",
    val attachmentName: String = "",
    val attachmentMime: String = "",
    val attachmentSize: Long = 0L,
    val attachmentChunkCount: Long = 0L,
    val attachmentInlineBase64: String = "",
    val voiceDurationMs: Long = 0L,
    val voiceWaveform: List<Long> = emptyList(),
    val callKind: String = "",
    val callStatus: String = "",
    val callDurationSec: Long = 0L,
    val readBy: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val memberUids: List<String> = emptyList(),
    val chatId: String = "",
    val kind: String = "voice",
    val status: String = "ringing",
    val sdpOffer: String = "",
    val sdpAnswer: String = "",
    val callerMuted: Boolean = false,
    val calleeMuted: Boolean = false,
    val callerVideoOff: Boolean = false,
    val calleeVideoOff: Boolean = false,
    val durationSec: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun peerNameFor(currentUid: String): String =
        if (callerId == currentUid) calleeName else callerName

    fun peerIdFor(currentUid: String): String =
        if (callerId == currentUid) calleeId else callerId
}

@Keep
@IgnoreExtraProperties
data class IceCandidateDoc(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
