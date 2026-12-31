package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ChatMessage
import com.example.data.ChatThread
import com.example.data.UiState
import com.example.media.FileAttachmentHelper
import com.example.media.PlaybackState
import com.example.ui.components.TypingDots
import com.example.ui.components.VesperAvatar
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatMessageTime
import com.example.ui.theme.LocalVesperColors
import java.io.File

private val QuickEmojis = listOf("👍", "❤️", "😂", "🔥", "🎉", "🙏")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    chat: ChatThread,
    currentUserId: String,
    messagesState: UiState<List<ChatMessage>>,
    replyingTo: ChatMessage?,
    isUploading: Boolean,
    isRecordingVoice: Boolean,
    recordingDurationMs: Long,
    liveAmplitudes: List<Float>,
    playbackState: PlaybackState,
    attachmentCache: Map<String, File>,
    loadingAttachments: Set<String>,
    showWallpaper: Boolean,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onSendText: (String) -> Unit,
    onSetReply: (ChatMessage?) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onDeleteMessage: (ChatMessage) -> Unit,
    onStartVoiceRecord: () -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onSendVoiceRecord: () -> Unit,
    onPlayPauseVoice: (ChatMessage) -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onLoadAttachment: (ChatMessage) -> Unit,
    onOpenAttachment: (ChatMessage, Boolean) -> Unit,
    onStartCall: (kind: String) -> Unit,
) {
    BackHandler(onBack = onBack)

    var draft by remember(chat.id) { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<ChatMessage?>(null) }

    val vesperColors = LocalVesperColors.current
    val listState = rememberLazyListState()
    val peerTyping = chat.typingUids.any { it != currentUserId }
    val title = chat.displayTitleFor(currentUserId)
    val canCall = chat.type == "direct" && chat.peerUidFor(currentUserId) != null

    val messageCount = (messagesState as? UiState.Success)?.data?.size ?: 0
    LaunchedEffect(messageCount) {
        if (messageCount > 0) {
            listState.animateScrollToItem(messageCount - 1)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (showWallpaper) {
            AsyncImage(
                model = if (vesperColors.isDark) R.drawable.img_chat_wallpaper_dark else R.drawable.img_chat_wallpaper,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alpha = if (vesperColors.isDark) 0.9f else 0.72f,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            // Top bar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 2.dp,
                shadowElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    if (chat.type == "group") {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Groups, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        }
                    } else {
                        VesperAvatar(
                            name = title,
                            photoUrl = chat.peerPhotoFor(currentUserId),
                            size = 40.dp,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (peerTyping) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                TypingDots()
                                Text("typing...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            Text(
                                text = when {
                                    chat.type == "group" -> "${chat.memberUids.size} members"
                                    chat.peerUidFor(currentUserId) == null -> "Private cloud notebook"
                                    else -> "Online"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (canCall) {
                        IconButton(
                            onClick = { onStartCall("voice") },
                            modifier = Modifier.testTag("chat_voice_call_button"),
                        ) {
                            Icon(Icons.Rounded.Call, "Start voice call", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(
                            onClick = { onStartCall("video") },
                            modifier = Modifier.testTag("chat_video_call_button"),
                        ) {
                            Icon(Icons.Rounded.Videocam, "Start video call", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton(onClick = onTogglePin, modifier = Modifier.testTag("chat_pin_button")) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = if (currentUserId in chat.pinnedBy) "Unpin chat" else "Pin chat",
                            tint = if (currentUserId in chat.pinnedBy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (isUploading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Message timeline
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (messagesState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    is UiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        ) {
                            Text(
                                text = messagesState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    is UiState.Success -> {
                        if (messagesState.data.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                modifier = Modifier.align(Alignment.Center).padding(28.dp),
                            ) {
                                Text(
                                    text = "Say hello, send a voice note, or attach a file to kick things off.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(messagesState.data, key = { it.id }) { msg ->
                                    if (msg.type == "call") {
                                        CallLogBubble(message = msg)
                                    } else {
                                        val isMine = msg.senderId == currentUserId
                                        MessageBubble(
                                            message = msg,
                                            isMine = isMine,
                                            showSenderName = chat.type == "group" && !isMine,
                                            playbackState = playbackState,
                                            cachedFile = attachmentCache[msg.id],
                                            isLoadingAttachment = msg.id in loadingAttachments,
                                            onLongClick = { actionTarget = msg },
                                            onPlayPauseVoice = { onPlayPauseVoice(msg) },
                                            onLoadAttachment = { onLoadAttachment(msg) },
                                            onOpenAttachment = { share -> onOpenAttachment(msg, share) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Reply banner
            AnimatedVisibility(visible = replyingTo != null) {
                replyingTo?.let { reply ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(32.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = reply.senderName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = reply.text.ifBlank { reply.attachmentName.ifBlank { reply.type } },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onSetReply(null) }) {
                                Icon(Icons.Rounded.Close, "Cancel reply")
                            }
                        }
                    }
                }
            }

            // Composer bar (text / attach / live voice note recorder)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
            ) {
                if (isRecordingVoice) {
                    RecordingComposerBar(
                        durationMs = recordingDurationMs,
                        amplitudes = liveAmplitudes,
                        onCancel = onCancelVoiceRecord,
                        onSend = onSendVoiceRecord,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = { showAttachSheet = true },
                            modifier = Modifier.testTag("attach_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Attach photo or file",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                draft = it
                                onTypingChanged(it.isNotBlank())
                            },
                            placeholder = { Text("Message", style = MaterialTheme.typography.bodyLarge) },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                unfocusedBorderColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input"),
                        )

                        if (draft.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable {
                                        val txt = draft
                                        draft = ""
                                        onTypingChanged(false)
                                        onSendText(txt)
                                    }
                                    .testTag("send_message_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Send message",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable(onClick = onStartVoiceRecord)
                                    .testTag("record_voice_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Record voice note",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Share media or file", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AttachOptionCard(
                        icon = Icons.Rounded.Image,
                        label = "Photo",
                        subtitle = "Zero-permission picker",
                        tint = Color(0xFF0E7490),
                        modifier = Modifier.weight(1f).testTag("pick_photo_option"),
                        onClick = {
                            showAttachSheet = false
                            onPickImage()
                        },
                    )
                    AttachOptionCard(
                        icon = Icons.AutoMirrored.Rounded.InsertDriveFile,
                        label = "Document",
                        subtitle = "PDF, ZIP, audio, up to 2.4 MB",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).testTag("pick_file_option"),
                        onClick = {
                            showAttachSheet = false
                            onPickFile()
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    actionTarget?.let { target ->
        ModalBottomSheet(onDismissRequest = { actionTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    QuickEmojis.forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(48.dp)
                                .clickable {
                                    onToggleReaction(target, emoji)
                                    actionTarget = null
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                SheetActionRow(Icons.AutoMirrored.Rounded.Reply, "Reply") {
                    onSetReply(target)
                    actionTarget = null
                }
                if (target.type == "file" || target.type == "image") {
                    SheetActionRow(Icons.Rounded.Share, "Share file") {
                        onOpenAttachment(target, true)
                        actionTarget = null
                    }
                }
                if (target.senderId == currentUserId && !target.deleted) {
                    SheetActionRow(Icons.Rounded.Delete, "Delete message", tint = MaterialTheme.colorScheme.error) {
                        onDeleteMessage(target)
                        actionTarget = null
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun RecordingComposerBar(
    durationMs: Long,
    amplitudes: List<Float>,
    onCancel: () -> Unit,
    onSend: () -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "rec_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "rec_dot",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_voice_button")) {
            Icon(Icons.Rounded.Delete, "Cancel recording", tint = MaterialTheme.colorScheme.error)
        }
        Box(
            modifier = Modifier
                .size(10.dp)
                .alpha(dotAlpha)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error)
        )
        Text(
            text = formatDurationMs(durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Row(
            modifier = Modifier.weight(1f).height(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
        ) {
            amplitudes.takeLast(24).forEach { amp ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height((amp * 26f).coerceAtLeast(4f).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(48.dp)
                .clickable(onClick = onSend)
                .testTag("send_voice_button"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Stop, "Send voice note", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    showSenderName: Boolean,
    playbackState: PlaybackState,
    cachedFile: File?,
    isLoadingAttachment: Boolean,
    onLongClick: () -> Unit,
    onPlayPauseVoice: () -> Unit,
    onLoadAttachment: () -> Unit,
    onOpenAttachment: (share: Boolean) -> Unit,
) {
    val vesperColors = LocalVesperColors.current
    val bubbleColor = if (isMine) vesperColors.outgoingBubble else vesperColors.incomingBubble
    val textColor = if (isMine) vesperColors.outgoingBubbleText else vesperColors.incomingBubbleText
    val shape = if (isMine) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    }

    LaunchedEffect(message.id, message.type) {
        if (message.type == "image" && cachedFile == null) {
            onLoadAttachment()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = shape,
            color = bubbleColor,
            shadowElevation = if (vesperColors.isDark) 0.dp else 1.dp,
            modifier = Modifier
                .widthIn(min = 84.dp, max = 304.dp)
                .combinedClickable(onClick = {}, onLongClick = onLongClick)
                .testTag("msg_bubble_${message.id}"),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                }

                if (message.replyToText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(26.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text(message.replyToSender, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text(message.replyToText, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = textColor.copy(alpha = 0.8f))
                            }
                        }
                    }
                }

                when {
                    message.deleted -> {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = textColor.copy(alpha = 0.6f),
                        )
                    }
                    message.type == "voice" -> {
                        val isThisActive = playbackState.messageId == message.id
                        val isPlaying = isThisActive && playbackState.isPlaying
                        val progress = if (isThisActive) playbackState.progressFraction else 0f
                        val bars = message.voiceWaveform.ifEmpty { List(24) { 35L } }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 2.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable(onClick = onPlayPauseVoice)
                                    .testTag("play_voice_${message.id}"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when {
                                        isLoadingAttachment -> CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp,
                                        )
                                        isPlaying -> Icon(Icons.Rounded.Pause, "Pause voice note", tint = MaterialTheme.colorScheme.onPrimary)
                                        else -> Icon(Icons.Rounded.PlayArrow, "Play voice note", tint = MaterialTheme.colorScheme.onPrimary)
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(26.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    bars.take(26).forEachIndexed { idx, value ->
                                        val fraction = idx.toFloat() / bars.size.coerceAtLeast(1)
                                        val active = fraction <= progress && progress > 0f
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height((value.coerceIn(12L, 100L) / 100f * 24f).dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(
                                                    if (active) MaterialTheme.colorScheme.primary
                                                    else textColor.copy(alpha = 0.28f)
                                                )
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = if (isThisActive && playbackState.currentPositionMs > 0L) {
                                        formatDurationMs(playbackState.currentPositionMs)
                                    } else {
                                        formatDurationMs(message.voiceDurationMs)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor.copy(alpha = 0.72f),
                                )
                            }
                        }
                    }
                    message.type == "image" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onOpenAttachment(false) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (cachedFile != null) {
                                AsyncImage(
                                    model = cachedFile,
                                    contentDescription = message.attachmentName.ifBlank { "Shared image" },
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Loading photo...", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (message.text.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(message.text, style = MaterialTheme.typography.bodyLarge, color = textColor)
                        }
                    }
                    message.type == "file" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                .clickable { onOpenAttachment(false) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isLoadingAttachment) {
                                        CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = if (cachedFile != null) Icons.Rounded.OpenInNew else Icons.Rounded.Download,
                                            contentDescription = "Open file",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.attachmentName.ifBlank { "Attachment" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = textColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = FileAttachmentHelper.formatFileSize(message.attachmentSize),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor.copy(alpha = 0.7f),
                                )
                            }
                        }
                        if (message.text.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(message.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                    }
                    else -> {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                        )
                    }
                }

                Spacer(Modifier.height(3.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = formatMessageTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.65f),
                    )
                    if (isMine) {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = "Delivered",
                            tint = if (message.readBy.size > 1) vesperColors.readTick else textColor.copy(alpha = 0.45f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        if (message.reactions.isNotEmpty()) {
            val grouped = message.reactions.values.groupingBy { it }.eachCount()
            FlowRow(
                modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                grouped.forEach { (emoji, count) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallLogBubble(message: ChatMessage) {
    val vesperColors = LocalVesperColors.current
    val isMissed = message.callStatus == "missed" || message.callStatus == "declined"
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            tonalElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (message.callKind == "video") Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = null,
                    tint = if (isMissed) vesperColors.callEnd else vesperColors.callAccept,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun AttachOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = tint.copy(alpha = 0.1f),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(shape = CircleShape, color = tint, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = Color.White)
                }
            }
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = tint)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}
