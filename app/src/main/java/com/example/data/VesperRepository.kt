package com.example.data

import android.content.Context
import android.util.Base64
import com.example.R
import com.example.media.FileAttachmentHelper
import com.example.media.PreparedAttachment
import com.example.media.RecordedVoiceNote
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.Locale

class VesperRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val avatarPalette = listOf(
        "#0B7A6B", "#0E7490", "#4F46E5", "#B45309", "#BE185D", "#1D4ED8", "#047857", "#7C3AED"
    )

    fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun handleFlowError(error: Throwable, operationType: OperationType, path: String, uid: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    // --- USER PROFILE & PRESENCE ---
    suspend fun syncUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val dirPath = "directory/$uid"
        val piiPath = "users/$uid/private/info"
        return try {
            require(auth.currentUser?.uid == uid) { "Signed-in user mismatch." }
            val dirRef = db.collection("directory").document(uid)
            val existingSnap = dirRef.get().await()
            val cleanName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "Vesper User").take(80)
            val rawHandle = (user.email?.substringBefore("@") ?: cleanName)
                .lowercase(Locale.US)
                .replace(Regex("[^a-z0-9_]"), "")
                .take(24)
            val handle = if (rawHandle.length >= 2) rawHandle else "user_${uid.take(6).lowercase(Locale.US)}"
            val colorHex = avatarPalette[kotlin.math.abs(uid.hashCode()) % avatarPalette.size]
            val photoUrl = user.photoUrl?.toString()?.take(1000).orEmpty()

            if (!existingSnap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "handle" to handle,
                    "avatarColorHex" to colorHex,
                    "statusText" to "Available on Vesper",
                    "discoverable" to true,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (photoUrl.isNotBlank()) payload["photoUrl"] = photoUrl
                dirRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (photoUrl.isNotBlank()) updates["photoUrl"] = photoUrl
                dirRef.update(updates).await()
            }

            // Store PII (email) exclusively in owner-only private subcollection
            val email = user.email.orEmpty().take(200)
            val piiRef = db.collection("users").document(uid).collection("private").document("info")
            val piiSnap = piiRef.get().await()
            if (!piiSnap.exists()) {
                piiRef.set(
                    mapOf(
                        "userId" to uid,
                        "email" to email,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                piiRef.update(
                    mapOf(
                        "email" to email,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$dirPath | $piiPath")
            Result.failure(e)
        }
    }

    suspend fun updatePresence(userId: String, online: Boolean): Result<Unit> {
        val path = "directory/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("directory").document(uid).update(
                mapOf(
                    "online" to online,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileDetails(displayName: String, statusText: String, handle: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "directory/$uid"
        return try {
            val validName = displayName.trim().take(80)
            val validHandle = handle.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9_]"), "").take(32)
            require(validName.isNotEmpty()) { "Display name cannot be empty." }
            require(validHandle.length >= 2) { "Handle must be at least 2 characters." }
            db.collection("directory").document(uid).update(
                mapOf(
                    "displayName" to validName,
                    "handle" to validHandle,
                    "statusText" to statusText.trim().take(160),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeDirectoryUsers(currentUserId: String): Flow<List<DirectoryProfile>> = flow {
        val path = "directory"
        emitAll(
            db.collection(path)
                .whereEqualTo("discoverable", true)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(DirectoryProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.displayName.lowercase(Locale.US) }
                }
                .catch { error -> handleFlowError(error, OperationType.LIST, path, currentUserId) }
        )
    }

    fun observeMyProfile(currentUserId: String): Flow<DirectoryProfile?> = flow {
        val path = "directory/$currentUserId"
        emitAll(
            db.collection("directory").document(currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(DirectoryProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> handleFlowError(error, OperationType.GET, path, currentUserId) }
        )
    }

    // --- CHATS ---
    fun observeChats(currentUserId: String): Flow<List<ChatThread>> = flow {
        val path = "chats"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<ChatThread> { currentUserId in it.pinnedBy }
                                .thenByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
                        )
                }
                .catch { error -> handleFlowError(error, OperationType.LIST, path, currentUserId) }
        )
    }

    suspend fun createOrGetDirectChat(
        me: DirectoryProfile,
        peer: DirectoryProfile,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val isSelf = me.userId == peer.userId
        val memberUids = if (isSelf) listOf(uid) else listOf(uid, peer.userId).sorted()
        val chatId = if (isSelf) "saved_$uid" else "dm_${memberUids[0]}_${memberUids[1]}"
        val path = "chats/$chatId"
        return try {
            val docRef = db.collection("chats").document(chatId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val names = if (isSelf) {
                    mapOf(uid to me.displayName.ifBlank { "Me" })
                } else {
                    mapOf(
                        me.userId to me.displayName.ifBlank { "Me" },
                        peer.userId to peer.displayName.ifBlank { "User" },
                    )
                }
                val photos = buildMap<String, String> {
                    if (me.photoUrl.isNotBlank()) put(me.userId, me.photoUrl)
                    if (!isSelf && peer.photoUrl.isNotBlank()) put(peer.userId, peer.photoUrl)
                }
                val payload = mutableMapOf<String, Any>(
                    "type" to "direct",
                    "title" to if (isSelf) "Saved Messages" else "",
                    "memberUids" to memberUids,
                    "memberNames" to names,
                    "lastMessageText" to "",
                    "lastMessageType" to "none",
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "unreadBy" to emptyList<String>(),
                    "typingUids" to emptyList<String>(),
                    "pinnedBy" to emptyList<String>(),
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (photos.isNotEmpty()) payload["memberPhotos"] = photos
                docRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        title: String,
        me: DirectoryProfile,
        peers: List<DirectoryProfile>,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "chats"
        return try {
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Group name is required." }
            val allMembers = (listOf(me) + peers).distinctBy { it.userId }.take(20)
            val memberUids = allMembers.map { it.userId }
            val memberNames = allMembers.associate { it.userId to it.displayName.ifBlank { "Member" } }
            val memberPhotos = allMembers.filter { it.photoUrl.isNotBlank() }.associate { it.userId to it.photoUrl }
            val docRef = db.collection(path).document()
            val payload = mutableMapOf<String, Any>(
                "type" to "group",
                "title" to cleanTitle,
                "memberUids" to memberUids,
                "memberNames" to memberNames,
                "lastMessageText" to "${me.displayName.ifBlank { "Someone" }} created group",
                "lastMessageType" to "text",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "unreadBy" to memberUids.filter { it != uid },
                "typingUids" to emptyList<String>(),
                "pinnedBy" to emptyList<String>(),
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (memberPhotos.isNotEmpty()) payload["memberPhotos"] = memberPhotos
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePinChat(chat: ChatThread, currentUserId: String): Result<Unit> {
        val path = "chats/${chat.id}"
        return try {
            val uid = requireUserId()
            val nextPinned = if (currentUserId in chat.pinnedBy) {
                chat.pinnedBy - uid
            } else {
                (chat.pinnedBy + uid).distinct().take(20)
            }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "pinnedBy" to nextPinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markChatRead(chat: ChatThread, currentUserId: String): Result<Unit> {
        if (currentUserId !in chat.unreadBy) return Result.success(Unit)
        val path = "chats/${chat.id}"
        return try {
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "unreadBy" to FieldValue.arrayRemove(currentUserId),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setTyping(chatId: String, currentUserId: String, isTyping: Boolean): Result<Unit> {
        val path = "chats/$chatId"
        return try {
            val op = if (isTyping) FieldValue.arrayUnion(currentUserId) else FieldValue.arrayRemove(currentUserId)
            db.collection("chats").document(chatId).update(
                mapOf(
                    "typingUids" to op,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- MESSAGES ---
    fun observeMessages(chatId: String, currentUserId: String): Flow<List<ChatMessage>> = flow {
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error -> handleFlowError(error, OperationType.LIST, path, currentUserId) }
        )
    }

    private suspend fun updateChatPreview(
        chat: ChatThread,
        senderId: String,
        previewText: String,
        messageType: String,
    ) {
        val unreadOthers = chat.memberUids.filter { it != senderId }.take(20)
        db.collection("chats").document(chat.id).update(
            mapOf(
                "lastMessageText" to previewText.take(500),
                "lastMessageType" to messageType,
                "lastMessageSenderId" to senderId,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "unreadBy" to unreadOthers,
                "typingUids" to FieldValue.arrayRemove(senderId),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun sendTextMessage(
        chat: ChatThread,
        senderName: String,
        text: String,
        replyTo: ChatMessage? = null,
    ): Result<Unit> {
        val path = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(4000)
            require(cleanText.isNotEmpty()) { "Message cannot be empty." }
            val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.ifBlank { "Vesper User" }.take(80),
                "memberUids" to chat.memberUids,
                "type" to "text",
                "text" to cleanText,
                "readBy" to listOf(uid),
                "reactions" to emptyMap<String, String>(),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (replyTo != null && replyTo.id.isNotBlank()) {
                payload["replyToId"] = replyTo.id.take(128)
                payload["replyToText"] = replyTo.text.ifBlank { replyTo.attachmentName.ifBlank { replyTo.type } }.take(300)
                payload["replyToSender"] = replyTo.senderName.take(80)
            }
            msgRef.set(payload).await()
            updateChatPreview(chat, uid, cleanText, "text")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendVoiceMessage(
        chat: ChatThread,
        senderName: String,
        voiceNote: RecordedVoiceNote,
    ): Result<Unit> {
        val path = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            require(voiceNote.bytes.size <= FileAttachmentHelper.MAX_ATTACHMENT_BYTES) {
                "Voice note exceeds sync limit."
            }
            val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
            val inline = voiceNote.bytes.size <= FileAttachmentHelper.INLINE_BASE64_LIMIT_BYTES
            val chunks = if (inline) emptyList() else FileAttachmentHelper.splitIntoBase64Chunks(voiceNote.bytes)

            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.ifBlank { "Vesper User" }.take(80),
                "memberUids" to chat.memberUids,
                "type" to "voice",
                "text" to "Voice message",
                "attachmentName" to voiceNote.file.name.take(180),
                "attachmentMime" to "audio/mp4",
                "attachmentSize" to voiceNote.bytes.size.toLong(),
                "attachmentChunkCount" to chunks.size.toLong(),
                "voiceDurationMs" to voiceNote.durationMs.coerceIn(0L, 600_000L),
                "voiceWaveform" to voiceNote.waveform.take(64),
                "readBy" to listOf(uid),
                "reactions" to emptyMap<String, String>(),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (inline) {
                payload["attachmentInlineBase64"] = Base64.encodeToString(voiceNote.bytes, Base64.NO_WRAP)
            }
            msgRef.set(payload).await()
            chunks.forEachIndexed { index, b64 ->
                msgRef.collection("chunks").document("chunk_$index").set(
                    mapOf(
                        "memberUids" to chat.memberUids,
                        "senderId" to uid,
                        "index" to index,
                        "data" to b64,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            val secs = (voiceNote.durationMs / 1000L).coerceAtLeast(1L)
            updateChatPreview(chat, uid, "Voice message (${secs}s)", "voice")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendAttachmentMessage(
        chat: ChatThread,
        senderName: String,
        attachment: PreparedAttachment,
        caption: String = "",
    ): Result<Unit> {
        val path = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
            val msgType = if (attachment.isImage) "image" else "file"
            val inline = attachment.bytes.size <= FileAttachmentHelper.INLINE_BASE64_LIMIT_BYTES
            val chunks = if (inline) emptyList() else FileAttachmentHelper.splitIntoBase64Chunks(attachment.bytes)
            val displayText = caption.trim().take(4000)

            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.ifBlank { "Vesper User" }.take(80),
                "memberUids" to chat.memberUids,
                "type" to msgType,
                "text" to displayText,
                "attachmentName" to attachment.fileName,
                "attachmentMime" to attachment.mimeType,
                "attachmentSize" to attachment.sizeBytes,
                "attachmentChunkCount" to chunks.size.toLong(),
                "readBy" to listOf(uid),
                "reactions" to emptyMap<String, String>(),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (inline) {
                payload["attachmentInlineBase64"] = Base64.encodeToString(attachment.bytes, Base64.NO_WRAP)
            }
            msgRef.set(payload).await()
            chunks.forEachIndexed { index, b64 ->
                msgRef.collection("chunks").document("chunk_$index").set(
                    mapOf(
                        "memberUids" to chat.memberUids,
                        "senderId" to uid,
                        "index" to index,
                        "data" to b64,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            val preview = if (attachment.isImage) {
                if (displayText.isNotBlank()) "Photo: $displayText" else "Photo"
            } else {
                attachment.fileName
            }
            updateChatPreview(chat, uid, preview, msgType)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun loadAttachmentFile(context: Context, message: ChatMessage): Result<File> {
        val path = "chats/${message.chatId}/messages/${message.id}/chunks"
        return try {
            val uid = requireUserId()
            val subfolder = if (message.type == "voice") "voice_notes" else "attachments"
            val targetName = "${message.id}_${message.attachmentName.ifBlank { "attachment" }}"
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val cachedFile = File(File(context.cacheDir, subfolder), targetName)
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                return Result.success(cachedFile)
            }

            val bytes: ByteArray = if (message.attachmentInlineBase64.isNotBlank()) {
                FileAttachmentHelper.decodeBase64(message.attachmentInlineBase64)
            } else {
                val snap = db.collection("chats").document(message.chatId)
                    .collection("messages").document(message.id)
                    .collection("chunks")
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                val sortedChunks = snap.documents
                    .mapNotNull { doc ->
                        val idx = (doc.getLong("index") ?: 0L).toInt()
                        val data = doc.getString("data") ?: return@mapNotNull null
                        idx to data
                    }
                    .sortedBy { it.first }
                if (sortedChunks.isEmpty()) {
                    return Result.failure(IllegalStateException("Attachment data not found."))
                }
                val combined = java.io.ByteArrayOutputStream()
                for ((_, b64) in sortedChunks) {
                    combined.write(FileAttachmentHelper.decodeBase64(b64))
                }
                combined.toByteArray()
            }

            val file = FileAttachmentHelper.saveToCache(context, subfolder, targetName, bytes)
            Result.success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun logCallMessage(
        chat: ChatThread,
        senderName: String,
        kind: String,
        status: String,
        durationSec: Long,
    ): Result<Unit> {
        val path = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
            val label = when {
                kind == "video" && status == "completed" -> "Video call · ${formatCallDuration(durationSec)}"
                kind == "voice" && status == "completed" -> "Voice call · ${formatCallDuration(durationSec)}"
                kind == "video" && status == "declined" -> "Declined video call"
                kind == "voice" && status == "declined" -> "Declined voice call"
                kind == "video" -> "Missed video call"
                else -> "Missed voice call"
            }
            msgRef.set(
                mapOf(
                    "chatId" to chat.id,
                    "senderId" to uid,
                    "senderName" to senderName.ifBlank { "Vesper User" }.take(80),
                    "memberUids" to chat.memberUids,
                    "type" to "call",
                    "text" to label,
                    "callKind" to kind,
                    "callStatus" to status,
                    "callDurationSec" to durationSec.coerceIn(0L, 86_400L),
                    "readBy" to listOf(uid),
                    "reactions" to emptyMap<String, String>(),
                    "edited" to false,
                    "deleted" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            updateChatPreview(chat, uid, label, "call")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(chatId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val path = "chats/$chatId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val next = message.reactions.toMutableMap()
            if (next[uid] == emoji) next.remove(uid) else next[uid] = emoji
            db.collection("chats").document(chatId).collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to next,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("chats").document(chatId).collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to "This message was deleted",
                        "deleted" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- VOICE & VIDEO CALL SIGNALING ---
    fun observeMyCalls(currentUserId: String): Flow<List<CallSession>> = flow {
        val path = "calls"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error -> handleFlowError(error, OperationType.LIST, path, currentUserId) }
        )
    }

    fun observeCallSession(callId: String): Flow<CallSession?> = flow {
        val uid = requireUserId()
        val path = "calls/$callId"
        emitAll(
            db.collection("calls").document(callId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> handleFlowError(error, OperationType.GET, path, uid) }
        )
    }

    suspend fun createCallSession(
        callerName: String,
        calleeId: String,
        calleeName: String,
        chatId: String,
        kind: String,
    ): Result<CallSession> {
        val path = "calls"
        return try {
            val uid = requireUserId()
            val ref = db.collection("calls").document()
            val members = listOf(uid, calleeId).distinct()
            require(members.size == 2) { "Calls require another participant." }
            val payload = mapOf(
                "callerId" to uid,
                "callerName" to callerName.ifBlank { "Caller" }.take(80),
                "calleeId" to calleeId,
                "calleeName" to calleeName.ifBlank { "User" }.take(80),
                "memberUids" to members,
                "chatId" to chatId,
                "kind" to kind,
                "status" to "ringing",
                "callerMuted" to false,
                "calleeMuted" to false,
                "callerVideoOff" to (kind == "voice"),
                "calleeVideoOff" to (kind == "voice"),
                "durationSec" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(
                CallSession(
                    id = ref.id,
                    callerId = uid,
                    callerName = callerName.ifBlank { "Caller" },
                    calleeId = calleeId,
                    calleeName = calleeName.ifBlank { "User" },
                    memberUids = members,
                    chatId = chatId,
                    kind = kind,
                    status = "ringing",
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCallFields(callId: String, updates: Map<String, Any>): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            val payload = updates.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("calls").document(callId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addIceCandidate(
        callId: String,
        memberUids: List<String>,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String,
    ): Result<Unit> {
        val path = "calls/$callId/candidates"
        return try {
            val uid = requireUserId()
            val ref = db.collection("calls").document(callId).collection("candidates").document()
            ref.set(
                mapOf(
                    "senderId" to uid,
                    "memberUids" to memberUids,
                    "sdpMid" to sdpMid.take(64),
                    "sdpMLineIndex" to sdpMLineIndex.coerceIn(0, 32),
                    "candidate" to candidate.take(4000),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeIceCandidates(callId: String, currentUserId: String): Flow<List<IceCandidateDoc>> = flow {
        val path = "calls/$callId/candidates"
        emitAll(
            db.collection("calls").document(callId).collection("candidates")
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(IceCandidateDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error -> handleFlowError(error, OperationType.LIST, path, currentUserId) }
        )
    }
}

fun formatCallDuration(totalSec: Long): String {
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
