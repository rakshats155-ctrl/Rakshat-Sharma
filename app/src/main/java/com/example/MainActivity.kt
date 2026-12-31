package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.performSignOut
import com.example.data.CallSession
import com.example.data.PrefsStore
import com.example.data.VesperRepository
import com.example.ui.VesperViewModel
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IncomingCallBanner
import com.example.ui.theme.VesperTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefsStore = remember { PrefsStore(applicationContext) }
            val useSystemTheme by prefsStore.useSystemTheme.collectAsState(initial = true)
            val storedDark by prefsStore.darkMode.collectAsState(initial = false)
            val showWallpaper by prefsStore.showWallpaper.collectAsState(initial = true)
            val effectiveDark = if (useSystemTheme) isSystemInDarkTheme() else storedDark
            val appScope = rememberCoroutineScope()

            VesperTheme(darkTheme = effectiveDark) {
                AppContent(
                    isDarkMode = effectiveDark,
                    showWallpaper = showWallpaper,
                    onToggleDarkMode = { enabled ->
                        appScope.launch { prefsStore.setDarkMode(enabled) }
                    },
                    onToggleWallpaper = { enabled ->
                        appScope.launch { prefsStore.setShowWallpaper(enabled) }
                    },
                )
            }
        }
    }
}

@Composable
private fun AppContent(
    isDarkMode: Boolean,
    showWallpaper: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleWallpaper: (Boolean) -> Unit,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedApp(
                currentUserId = user.uid,
                isDarkMode = isDarkMode,
                showWallpaper = showWallpaper,
                onToggleDarkMode = onToggleDarkMode,
                onToggleWallpaper = onToggleWallpaper,
            )
        }
    }
}

@Composable
private fun AuthenticatedApp(
    currentUserId: String,
    isDarkMode: Boolean,
    showWallpaper: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleWallpaper: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: VesperViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VesperViewModel(
                    repository = VesperRepository(db),
                    currentUserId = currentUserId,
                    appContext = app.applicationContext,
                    firebaseUser = Firebase.auth.currentUser,
                )
            }
        }
    )

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val activeChatId by viewModel.activeChatId.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
    val callsState by viewModel.callsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val isUploading by viewModel.isUploadingAttachment.collectAsStateWithLifecycle()
    val isRecordingVoice by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
    val recordingDurationMs by viewModel.recordingDurationMs.collectAsStateWithLifecycle()
    val liveAmplitudes by viewModel.liveAmplitudes.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val attachmentCache by viewModel.attachmentCache.collectAsStateWithLifecycle()
    val loadingAttachments by viewModel.loadingAttachments.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingCall.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Pending actions waiting for runtime permissions
    var pendingVoiceStart by remember { mutableStateOf(false) }
    var pendingCallRequest by remember { mutableStateOf<CallPermissionRequest?>(null) }

    val recordAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingVoiceStart) {
            viewModel.startVoiceRecording()
        } else if (!granted) {
            scope.launch { snackbarHostState.showSnackbar("Microphone permission is required for voice notes.") }
        }
        pendingVoiceStart = false
    }

    val callPermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val req = pendingCallRequest
        pendingCallRequest = null
        val audioGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val cameraGranted = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (req != null) {
            if (req.incoming != null) {
                viewModel.acceptIncomingCall(req.incoming, cameraGranted, audioGranted)
            } else {
                viewModel.startOutgoingCall(
                    calleeId = req.calleeId,
                    calleeName = req.calleeName,
                    chatId = req.chatId,
                    kind = req.kind,
                    hasCameraPermission = cameraGranted,
                    hasAudioPermission = audioGranted,
                )
            }
        }
    }

    // Zero-permission Photo Picker & SAF File Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val chat = viewModel.findChatById(activeChatId)
        if (uri != null && chat != null) {
            viewModel.sendUriAttachment(chat, uri, forceImage = true)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val chat = viewModel.findChatById(activeChatId)
        if (uri != null && chat != null) {
            viewModel.sendUriAttachment(chat, uri, forceImage = false)
        }
    }

    val launchCallWithPermissions: (CallPermissionRequest) -> Unit = { req ->
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (req.kind == "video" &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.CAMERA)
            }
        }
        if (needed.isEmpty()) {
            val audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (req.incoming != null) {
                viewModel.acceptIncomingCall(req.incoming, cameraGranted, audioGranted)
            } else {
                viewModel.startOutgoingCall(req.calleeId, req.calleeName, req.chatId, req.kind, cameraGranted, audioGranted)
            }
        } else {
            pendingCallRequest = req
            callPermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val currentChat = viewModel.findChatById(activeChatId)
        if (currentChat != null) {
            ChatScreen(
                chat = currentChat,
                currentUserId = currentUserId,
                messagesState = messagesState,
                replyingTo = replyingTo,
                isUploading = isUploading,
                isRecordingVoice = isRecordingVoice,
                recordingDurationMs = recordingDurationMs,
                liveAmplitudes = liveAmplitudes,
                playbackState = playbackState,
                attachmentCache = attachmentCache,
                loadingAttachments = loadingAttachments,
                showWallpaper = showWallpaper,
                onBack = { viewModel.closeChat() },
                onTogglePin = { viewModel.togglePin(currentChat) },
                onTypingChanged = { hasText -> viewModel.onTypingChanged(currentChat.id, hasText) },
                onSendText = { text -> viewModel.sendText(currentChat, text) },
                onSetReply = { viewModel.setReplyTarget(it) },
                onToggleReaction = { msg, emoji -> viewModel.toggleReaction(currentChat.id, msg, emoji) },
                onDeleteMessage = { msg -> viewModel.deleteMessage(currentChat.id, msg.id) },
                onStartVoiceRecord = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        viewModel.startVoiceRecording()
                    } else {
                        pendingVoiceStart = true
                        recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onCancelVoiceRecord = { viewModel.cancelVoiceRecording() },
                onSendVoiceRecord = { viewModel.finishAndSendVoiceNote(currentChat) },
                onPlayPauseVoice = { viewModel.playOrPauseVoiceNote(it) },
                onPickImage = {
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPickFile = {
                    filePickerLauncher.launch(arrayOf("*/*"))
                },
                onLoadAttachment = { viewModel.loadAttachmentIfNeeded(it) },
                onOpenAttachment = { msg, share -> viewModel.openAttachment(msg, share) },
                onStartCall = { kind ->
                    val peerUid = currentChat.peerUidFor(currentUserId) ?: return@ChatScreen
                    val peerName = currentChat.displayTitleFor(currentUserId)
                    launchCallWithPermissions(
                        CallPermissionRequest(
                            calleeId = peerUid,
                            calleeName = peerName,
                            chatId = currentChat.id,
                            kind = kind,
                        )
                    )
                },
            )
        } else {
            HomeScreen(
                currentUserId = currentUserId,
                selectedTab = selectedTab,
                onSelectTab = { viewModel.selectTab(it) },
                myProfile = myProfile,
                chatsState = chatsState,
                directoryState = directoryState,
                callsState = callsState,
                isDarkMode = isDarkMode,
                showWallpaper = showWallpaper,
                onToggleDarkMode = onToggleDarkMode,
                onToggleWallpaper = onToggleWallpaper,
                onOpenChat = { viewModel.openChat(it) },
                onStartDirectChat = { viewModel.startDirectChat(it) },
                onCreateGroup = { title, peers -> viewModel.createGroup(title, peers) },
                onTogglePinChat = { viewModel.togglePin(it) },
                onStartCall = { calleeId, calleeName, chatId, kind ->
                    launchCallWithPermissions(
                        CallPermissionRequest(
                            calleeId = calleeId,
                            calleeName = calleeName,
                            chatId = chatId,
                            kind = kind,
                        )
                    )
                },
                onUpdateProfile = { name, handle, status -> viewModel.updateProfile(name, handle, status) },
                onSignOut = {
                    performSignOut(
                        credentialManager = credentialManager,
                        scope = scope,
                        onBeforeAuthSignOut = { viewModel.prepareSignOut() },
                    )
                },
            )
        }

        // Incoming call banner overlay
        AnimatedVisibility(
            visible = incomingCall != null && activeCall == null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            incomingCall?.let { session ->
                IncomingCallBanner(
                    session = session,
                    onAccept = {
                        launchCallWithPermissions(
                            CallPermissionRequest(
                                calleeId = session.callerId,
                                calleeName = session.callerName,
                                chatId = session.chatId,
                                kind = session.kind,
                                incoming = session,
                            )
                        )
                    },
                    onDecline = { viewModel.declineIncomingCall(session) },
                )
            }
        }

        // Full-screen Active Voice & Video Call overlay
        AnimatedVisibility(
            visible = activeCall != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            activeCall?.let { callState ->
                ActiveCallScreen(
                    callState = callState,
                    currentUserId = currentUserId,
                    rtcEngine = viewModel.activeRtcEngine,
                    onToggleMute = { viewModel.toggleCallMute() },
                    onToggleVideo = { viewModel.toggleCallVideo() },
                    onToggleSpeaker = { viewModel.toggleCallSpeaker() },
                    onSwitchCamera = { viewModel.switchCallCamera() },
                    onEndCall = { viewModel.endActiveCall() },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp),
        )
    }
}

private data class CallPermissionRequest(
    val calleeId: String,
    val calleeName: String,
    val chatId: String,
    val kind: String,
    val incoming: CallSession? = null,
)
