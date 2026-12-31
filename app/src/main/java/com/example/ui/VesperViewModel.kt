package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CallSession
import com.example.data.ChatMessage
import com.example.data.ChatThread
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.data.VesperRepository
import com.example.media.FileAttachmentHelper
import com.example.media.PlaybackState
import com.example.media.VoiceNoteManager
import com.example.webrtc.WebRtcCallEngine
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.webrtc.PeerConnection
import java.io.File

enum class MainTab { CHATS, CALLS, PEOPLE, SETTINGS }

data class ActiveCallUiState(
    val session: CallSession,
    val isOutgoing: Boolean,
    val connectionLabel: String = "Ringing...",
    val elapsedSec: Long = 0L,
    val isMuted: Boolean = false,
    val isVideoEnabled: Boolean = false,
    val isSpeakerOn: Boolean = false,
)

class VesperViewModel(
    private val repository: VesperRepository,
    val currentUserId: String,
    private val appContext: Context,
    private val firebaseUser: FirebaseUser?,
) : ViewModel() {

    val voiceNoteManager = VoiceNoteManager(appContext)
    val playbackState: StateFlow<PlaybackState> = voiceNoteManager.playbackState
    val isRecordingVoice: StateFlow<Boolean> = voiceNoteManager.isRecording
    val recordingDurationMs: StateFlow<Long> = voiceNoteManager.recordingDurationMs
    val liveAmplitudes: StateFlow<List<Float>> = voiceNoteManager.liveAmplitudes

    private val _selectedTab = MutableStateFlow(MainTab.CHATS)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    private val _replyingTo = MutableStateFlow<ChatMessage?>(null)
    val replyingTo: StateFlow<ChatMessage?> = _replyingTo.asStateFlow()

    private val _isUploadingAttachment = MutableStateFlow(false)
    val isUploadingAttachment: StateFlow<Boolean> = _isUploadingAttachment.asStateFlow()

    private val _attachmentCache = MutableStateFlow<Map<String, File>>(emptyMap())
    val attachmentCache: StateFlow<Map<String, File>> = _attachmentCache.asStateFlow()

    private val _loadingAttachments = MutableStateFlow<Set<String>>(emptySet())
    val loadingAttachments: StateFlow<Set<String>> = _loadingAttachments.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _activeCall = MutableStateFlow<ActiveCallUiState?>(null)
    val activeCall: StateFlow<ActiveCallUiState?> = _activeCall.asStateFlow()

    private val _incomingCall = MutableStateFlow<CallSession?>(null)
    val incomingCall: StateFlow<CallSession?> = _incomingCall.asStateFlow()

    private var rtcEngine: WebRtcCallEngine? = null
    val activeRtcEngine: WebRtcCallEngine? get() = rtcEngine

    private var callSessionJob: Job? = null
    private var iceCandidatesJob: Job? = null
    private var callTimerJob: Job? = null
    private var typingDebounceJob: Job? = null
    private var messagesJob: Job? = null
    private val processedIceIds = mutableSetOf<String>()
    private var remoteOfferApplied = false
    private var remoteAnswerApplied = false
    private val ignoredIncomingCallIds = mutableSetOf<String>()

    private val _messagesState = MutableStateFlow<UiState<List<ChatMessage>>>(UiState.Loading)
    val messagesState: StateFlow<UiState<List<ChatMessage>>> = _messagesState.asStateFlow()

    val myProfile: StateFlow<DirectoryProfile?> = repository.observeMyProfile(currentUserId)
        .catch { error ->
            if (isPureCancellation(error)) throw error
            Log.w(TAG, "Profile observe error", error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val directoryState: StateFlow<UiState<List<DirectoryProfile>>> = repository.observeDirectoryUsers(currentUserId)
        .map<List<DirectoryProfile>, UiState<List<DirectoryProfile>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            emit(UiState.Error((fsErr ?: error).message ?: "Failed to load people"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val chatsState: StateFlow<UiState<List<ChatThread>>> = repository.observeChats(currentUserId)
        .map<List<ChatThread>, UiState<List<ChatThread>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            emit(UiState.Error((fsErr ?: error).message ?: "Failed to load chats"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val callsState: StateFlow<UiState<List<CallSession>>> = repository.observeMyCalls(currentUserId)
        .map<List<CallSession>, UiState<List<CallSession>>> { list ->
            handleIncomingCallScan(list)
            UiState.Success(list)
        }
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            emit(UiState.Error((fsErr ?: error).message ?: "Failed to load call history"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            firebaseUser?.let {
                repository.syncUserProfile(it).onFailure { err ->
                    _toastMessage.tryEmit("Profile sync warning: ${err.localizedMessage ?: "error"}")
                }
            }
        }
    }

    private fun handleIncomingCallScan(calls: List<CallSession>) {
        if (_activeCall.value != null) {
            _incomingCall.value = null
            return
        }
        val ringing = calls.firstOrNull {
            it.status == "ringing" &&
                it.calleeId == currentUserId &&
                it.id.isNotBlank() &&
                it.id !in ignoredIncomingCallIds
        }
        _incomingCall.value = ringing
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun openChat(chat: ChatThread) {
        _activeChatId.value = chat.id
        _replyingTo.value = null
        voiceNoteManager.stopPlayback()
        startObservingMessages(chat.id)
        viewModelScope.launch {
            repository.markChatRead(chat, currentUserId)
        }
    }

    fun openChatById(chatId: String) {
        _activeChatId.value = chatId
        _replyingTo.value = null
        voiceNoteManager.stopPlayback()
        startObservingMessages(chatId)
    }

    fun closeChat() {
        val closingId = _activeChatId.value
        _activeChatId.value = null
        _replyingTo.value = null
        messagesJob?.cancel()
        messagesJob = null
        _messagesState.value = UiState.Loading
        voiceNoteManager.releaseAll()
        if (closingId != null) {
            viewModelScope.launch {
                repository.setTyping(closingId, currentUserId, false)
            }
        }
    }

    private fun startObservingMessages(chatId: String) {
        messagesJob?.cancel()
        _messagesState.value = UiState.Loading
        messagesJob = viewModelScope.launch {
            repository.observeMessages(chatId, currentUserId)
                .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                .catch { error ->
                    val fsErr = unwrapFirestoreError(error)
                    if (fsErr == null && error is CancellationException) throw error
                    emit(UiState.Error((fsErr ?: error).message ?: "Failed to load messages"))
                }
                .collect { state ->
                    _messagesState.value = state
                    if (state is UiState.Success) {
                        val chat = findChatById(chatId)
                        if (chat != null && currentUserId in chat.unreadBy) {
                            repository.markChatRead(chat, currentUserId)
                        }
                    }
                }
        }
    }

    fun findChatById(chatId: String?): ChatThread? {
        if (chatId.isNullOrBlank()) return null
        val state = chatsState.value
        return if (state is UiState.Success) state.data.firstOrNull { it.id == chatId } else null
    }

    fun startDirectChat(peer: DirectoryProfile) {
        val me = myProfile.value ?: fallbackProfile()
        viewModelScope.launch {
            repository.createOrGetDirectChat(me, peer)
                .onSuccess { chatId ->
                    openChatById(chatId)
                }
                .onFailure { err ->
                    _toastMessage.tryEmit(err.localizedMessage ?: "Couldn't open chat")
                }
        }
    }

    fun createGroup(title: String, peers: List<DirectoryProfile>) {
        val me = myProfile.value ?: fallbackProfile()
        viewModelScope.launch {
            repository.createGroupChat(title, me, peers)
                .onSuccess { chatId ->
                    _toastMessage.tryEmit("Group \"$title\" created")
                    openChatById(chatId)
                }
                .onFailure { err ->
                    _toastMessage.tryEmit(err.localizedMessage ?: "Couldn't create group")
                }
        }
    }

    fun togglePin(chat: ChatThread) {
        viewModelScope.launch {
            repository.togglePinChat(chat, currentUserId)
                .onFailure { _toastMessage.tryEmit("Unable to update pin state") }
        }
    }

    fun setReplyTarget(message: ChatMessage?) {
        _replyingTo.value = message
    }

    fun onTypingChanged(chatId: String, hasText: Boolean) {
        typingDebounceJob?.cancel()
        typingDebounceJob = viewModelScope.launch {
            repository.setTyping(chatId, currentUserId, hasText)
            if (hasText) {
                delay(3500L)
                repository.setTyping(chatId, currentUserId, false)
            }
        }
    }

    fun sendText(chat: ChatThread, text: String) {
        val senderName = myProfile.value?.displayName ?: firebaseUser?.displayName ?: "Vesper User"
        val reply = _replyingTo.value
        _replyingTo.value = null
        viewModelScope.launch {
            repository.sendTextMessage(chat, senderName, text, reply)
                .onFailure { err -> _toastMessage.tryEmit(err.localizedMessage ?: "Failed to send message") }
        }
    }

    fun toggleReaction(chatId: String, message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleReaction(chatId, message, emoji)
        }
    }

    fun deleteMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.deleteMessage(chatId, messageId)
                .onFailure { _toastMessage.tryEmit("Failed to delete message") }
        }
    }

    // --- VOICE NOTES ---
    fun startVoiceRecording() {
        voiceNoteManager.startRecording(viewModelScope)
            .onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Microphone unavailable")
            }
    }

    fun cancelVoiceRecording() {
        voiceNoteManager.cancelRecording()
    }

    fun finishAndSendVoiceNote(chat: ChatThread) {
        val senderName = myProfile.value?.displayName ?: firebaseUser?.displayName ?: "Vesper User"
        voiceNoteManager.stopAndFinishRecording()
            .onSuccess { recorded ->
                viewModelScope.launch {
                    _isUploadingAttachment.value = true
                    repository.sendVoiceMessage(chat, senderName, recorded)
                        .onFailure { err -> _toastMessage.tryEmit(err.localizedMessage ?: "Failed sending voice note") }
                    _isUploadingAttachment.value = false
                }
            }
            .onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Voice note too short")
            }
    }

    fun playOrPauseVoiceNote(message: ChatMessage) {
        val current = playbackState.value
        if (current.messageId == message.id && _attachmentCache.value.containsKey(message.id)) {
            voiceNoteManager.togglePlay(
                scope = viewModelScope,
                messageId = message.id,
                audioFile = _attachmentCache.value[message.id]!!,
                expectedDurationMs = message.voiceDurationMs,
            )
            return
        }
        viewModelScope.launch {
            val file = ensureAttachmentLoaded(message) ?: return@launch
            voiceNoteManager.togglePlay(
                scope = viewModelScope,
                messageId = message.id,
                audioFile = file,
                expectedDurationMs = message.voiceDurationMs,
            )
        }
    }

    // --- FILE & IMAGE SHARING ---
    fun sendUriAttachment(chat: ChatThread, uri: Uri, forceImage: Boolean, caption: String = "") {
        val senderName = myProfile.value?.displayName ?: firebaseUser?.displayName ?: "Vesper User"
        viewModelScope.launch {
            _isUploadingAttachment.value = true
            FileAttachmentHelper.readUri(appContext, uri, forceImage)
                .onSuccess { prepared ->
                    repository.sendAttachmentMessage(chat, senderName, prepared, caption)
                        .onSuccess { _toastMessage.tryEmit("Sent ${prepared.fileName}") }
                        .onFailure { err -> _toastMessage.tryEmit(err.localizedMessage ?: "Upload failed") }
                }
                .onFailure { err ->
                    _toastMessage.tryEmit(err.localizedMessage ?: "Couldn't read selected file")
                }
            _isUploadingAttachment.value = false
        }
    }

    fun loadAttachmentIfNeeded(message: ChatMessage) {
        if (message.id.isBlank()) return
        if (_attachmentCache.value.containsKey(message.id) || message.id in _loadingAttachments.value) return
        viewModelScope.launch {
            ensureAttachmentLoaded(message)
        }
    }

    fun openAttachment(message: ChatMessage, share: Boolean = false) {
        viewModelScope.launch {
            val file = ensureAttachmentLoaded(message) ?: return@launch
            try {
                if (share) {
                    FileAttachmentHelper.shareFileWithSystem(appContext, file, message.attachmentMime)
                } else {
                    FileAttachmentHelper.openFileWithSystem(appContext, file, message.attachmentMime)
                }
            } catch (_: Exception) {
                _toastMessage.tryEmit("No app found to open ${message.attachmentName}")
            }
        }
    }

    private suspend fun ensureAttachmentLoaded(message: ChatMessage): File? {
        _attachmentCache.value[message.id]?.let { if (it.exists()) return it }
        if (message.id in _loadingAttachments.value) return null
        _loadingAttachments.value = _loadingAttachments.value + message.id
        return try {
            repository.loadAttachmentFile(appContext, message)
                .onSuccess { file ->
                    _attachmentCache.value = _attachmentCache.value + (message.id to file)
                }
                .onFailure { err ->
                    _toastMessage.tryEmit(err.localizedMessage ?: "Attachment download failed")
                }
                .getOrNull()
        } finally {
            _loadingAttachments.value = _loadingAttachments.value - message.id
        }
    }

    // --- PROFILE ---
    fun updateProfile(displayName: String, handle: String, statusText: String) {
        viewModelScope.launch {
            repository.updateProfileDetails(displayName, statusText, handle)
                .onSuccess { _toastMessage.tryEmit("Profile updated") }
                .onFailure { err -> _toastMessage.tryEmit(err.localizedMessage ?: "Update failed") }
        }
    }

    // --- VOICE & VIDEO CALLING (REAL WEBRTC + FIRESTORE SIGNALING) ---
    fun startOutgoingCall(
        calleeId: String,
        calleeName: String,
        chatId: String,
        kind: String,
        hasCameraPermission: Boolean,
        hasAudioPermission: Boolean,
    ) {
        if (calleeId == currentUserId) {
            _toastMessage.tryEmit("Pick another person to start a call.")
            return
        }
        val callerName = myProfile.value?.displayName ?: firebaseUser?.displayName ?: "Vesper User"
        viewModelScope.launch {
            repository.createCallSession(callerName, calleeId, calleeName, chatId, kind)
                .onSuccess { session ->
                    setupRtcAndObserve(
                        session = session,
                        isOutgoing = true,
                        hasCameraPermission = hasCameraPermission,
                        hasAudioPermission = hasAudioPermission,
                    )
                }
                .onFailure { err ->
                    _toastMessage.tryEmit(err.localizedMessage ?: "Could not place call")
                }
        }
    }

    fun acceptIncomingCall(
        session: CallSession,
        hasCameraPermission: Boolean,
        hasAudioPermission: Boolean,
    ) {
        _incomingCall.value = null
        setupRtcAndObserve(
            session = session,
            isOutgoing = false,
            hasCameraPermission = hasCameraPermission,
            hasAudioPermission = hasAudioPermission,
        )
        viewModelScope.launch {
            repository.updateCallFields(session.id, mapOf("status" to "accepted"))
        }
    }

    fun declineIncomingCall(session: CallSession) {
        ignoredIncomingCallIds.add(session.id)
        _incomingCall.value = null
        viewModelScope.launch {
            repository.updateCallFields(session.id, mapOf("status" to "declined"))
        }
    }

    private fun setupRtcAndObserve(
        session: CallSession,
        isOutgoing: Boolean,
        hasCameraPermission: Boolean,
        hasAudioPermission: Boolean,
    ) {
        cleanupCallResources()
        processedIceIds.clear()
        remoteOfferApplied = false
        remoteAnswerApplied = false

        val isVideo = session.kind == "video"
        val engine = WebRtcCallEngine(
            context = appContext,
            onLocalIceCandidate = { candidate ->
                viewModelScope.launch {
                    repository.addIceCandidate(
                        callId = session.id,
                        memberUids = session.memberUids,
                        sdpMid = candidate.sdpMid ?: "0",
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp,
                    )
                }
            },
            onConnectionStateChanged = { state ->
                val label = when (state) {
                    PeerConnection.PeerConnectionState.CONNECTED -> "Connected"
                    PeerConnection.PeerConnectionState.CONNECTING -> "Connecting..."
                    PeerConnection.PeerConnectionState.DISCONNECTED -> "Reconnecting..."
                    PeerConnection.PeerConnectionState.FAILED -> "Connection lost"
                    else -> null
                }
                if (label != null) {
                    _activeCall.value = _activeCall.value?.copy(connectionLabel = label)
                }
            },
        )
        rtcEngine = engine
        engine.start(isVideo, hasCameraPermission, hasAudioPermission)

        _activeCall.value = ActiveCallUiState(
            session = session,
            isOutgoing = isOutgoing,
            connectionLabel = if (isOutgoing) "Ringing..." else "Connecting...",
            isVideoEnabled = engine.isVideoEnabled.value,
            isSpeakerOn = engine.isSpeakerOn.value,
        )

        if (isOutgoing) {
            engine.createOffer(isVideo) { sdp ->
                viewModelScope.launch {
                    repository.updateCallFields(session.id, mapOf("sdpOffer" to sdp))
                }
            }
        }

        callSessionJob = viewModelScope.launch {
            repository.observeCallSession(session.id)
                .catch { err ->
                    if (isPureCancellation(err)) throw err
                    Log.w(TAG, "Call observe error", err)
                }
                .collect { latest ->
                    latest ?: return@collect
                    val current = _activeCall.value ?: return@collect
                    _activeCall.value = current.copy(session = latest)

                    when (latest.status) {
                        "accepted" -> {
                            startCallTimerIfNeeded()
                            if (current.connectionLabel == "Ringing...") {
                                _activeCall.value = _activeCall.value?.copy(connectionLabel = "Connecting...")
                            }
                            if (isOutgoing && latest.sdpAnswer.isNotBlank() && !remoteAnswerApplied) {
                                remoteAnswerApplied = true
                                engine.setRemoteAnswer(latest.sdpAnswer)
                            }
                            if (!isOutgoing && latest.sdpOffer.isNotBlank() && !remoteOfferApplied) {
                                remoteOfferApplied = true
                                engine.setRemoteOfferAndCreateAnswer(latest.sdpOffer, isVideo) { answerSdp ->
                                    viewModelScope.launch {
                                        repository.updateCallFields(latest.id, mapOf("sdpAnswer" to answerSdp))
                                    }
                                }
                            }
                        }
                        "declined", "ended", "missed" -> {
                            _toastMessage.tryEmit(
                                when (latest.status) {
                                    "declined" -> "Call declined"
                                    "missed" -> "No answer"
                                    else -> "Call ended"
                                }
                            )
                            cleanupCallResources()
                            _activeCall.value = null
                        }
                    }

                    if (!isOutgoing && latest.status == "ringing" && latest.sdpOffer.isNotBlank() && !remoteOfferApplied) {
                        remoteOfferApplied = true
                        engine.setRemoteOfferAndCreateAnswer(latest.sdpOffer, isVideo) { answerSdp ->
                            viewModelScope.launch {
                                repository.updateCallFields(latest.id, mapOf("sdpAnswer" to answerSdp))
                            }
                        }
                    }
                }
        }

        iceCandidatesJob = viewModelScope.launch {
            repository.observeIceCandidates(session.id, currentUserId)
                .catch { err ->
                    if (isPureCancellation(err)) throw err
                    Log.w(TAG, "ICE observe error", err)
                }
                .collect { candidates ->
                    candidates.forEach { cand ->
                        if (cand.senderId != currentUserId && cand.id.isNotBlank() && processedIceIds.add(cand.id)) {
                            engine.addRemoteIceCandidate(cand.sdpMid, cand.sdpMLineIndex.toInt(), cand.candidate)
                        }
                    }
                }
        }
    }

    private fun startCallTimerIfNeeded() {
        if (callTimerJob != null) return
        callTimerJob = viewModelScope.launch {
            while (_activeCall.value != null) {
                delay(1000L)
                _activeCall.value = _activeCall.value?.let { it.copy(elapsedSec = it.elapsedSec + 1L) }
            }
        }
    }

    fun toggleCallMute() {
        val engine = rtcEngine ?: return
        val muted = engine.toggleMute()
        val current = _activeCall.value ?: return
        _activeCall.value = current.copy(isMuted = muted)
        val field = if (current.isOutgoing) "callerMuted" else "calleeMuted"
        viewModelScope.launch {
            repository.updateCallFields(current.session.id, mapOf(field to muted))
        }
    }

    fun toggleCallVideo() {
        val engine = rtcEngine ?: return
        val enabled = engine.toggleVideo()
        val current = _activeCall.value ?: return
        _activeCall.value = current.copy(isVideoEnabled = enabled)
        val field = if (current.isOutgoing) "callerVideoOff" else "calleeVideoOff"
        viewModelScope.launch {
            repository.updateCallFields(current.session.id, mapOf(field to !enabled))
        }
    }

    fun toggleCallSpeaker() {
        val engine = rtcEngine ?: return
        val speaker = engine.toggleSpeaker()
        _activeCall.value = _activeCall.value?.copy(isSpeakerOn = speaker)
    }

    fun switchCallCamera() {
        rtcEngine?.switchCamera()
    }

    fun endActiveCall() {
        val current = _activeCall.value ?: return
        val finalStatus = when {
            current.session.status == "accepted" || current.elapsedSec > 0L -> "ended"
            current.isOutgoing -> "missed"
            else -> "declined"
        }
        val duration = current.elapsedSec
        val chat = findChatById(current.session.chatId)
        val senderName = myProfile.value?.displayName ?: firebaseUser?.displayName ?: "Vesper User"

        cleanupCallResources()
        _activeCall.value = null

        viewModelScope.launch {
            repository.updateCallFields(
                current.session.id,
                mapOf("status" to finalStatus, "durationSec" to duration)
            )
            if (chat != null) {
                val logStatus = if (finalStatus == "ended") "completed" else finalStatus
                repository.logCallMessage(chat, senderName, current.session.kind, logStatus, duration)
            }
        }
    }

    private fun cleanupCallResources() {
        callSessionJob?.cancel()
        callSessionJob = null
        iceCandidatesJob?.cancel()
        iceCandidatesJob = null
        callTimerJob?.cancel()
        callTimerJob = null
        rtcEngine?.release()
        rtcEngine = null
    }

    suspend fun prepareSignOut() {
        cleanupCallResources()
        _activeCall.value = null
        voiceNoteManager.releaseAll()
        messagesJob?.cancel()
        repository.updatePresence(currentUserId, online = false)
    }

    private fun fallbackProfile(): DirectoryProfile = DirectoryProfile(
        id = currentUserId,
        userId = currentUserId,
        displayName = firebaseUser?.displayName ?: "Vesper User",
        handle = (firebaseUser?.email?.substringBefore("@") ?: "user").take(24),
        photoUrl = firebaseUser?.photoUrl?.toString().orEmpty(),
    )

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()

    private fun isPureCancellation(error: Throwable): Boolean =
        unwrapFirestoreError(error) == null && error is CancellationException

    override fun onCleared() {
        super.onCleared()
        cleanupCallResources()
        voiceNoteManager.releaseAll()
        messagesJob?.cancel()
        typingDebounceJob?.cancel()
    }

    private companion object {
        const val TAG = "VesperVM"
    }
}
