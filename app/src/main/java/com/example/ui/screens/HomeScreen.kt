package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CallSession
import com.example.data.ChatThread
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.data.formatCallDuration
import com.example.ui.MainTab
import com.example.ui.components.TypingDots
import com.example.ui.components.VesperAvatar
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.LocalVesperColors

private enum class ChatFilter(val label: String) {
    ALL("All"), UNREAD("Unread"), GROUPS("Groups"), PINNED("Pinned")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    currentUserId: String,
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    myProfile: DirectoryProfile?,
    chatsState: UiState<List<ChatThread>>,
    directoryState: UiState<List<DirectoryProfile>>,
    callsState: UiState<List<CallSession>>,
    isDarkMode: Boolean,
    showWallpaper: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleWallpaper: (Boolean) -> Unit,
    onOpenChat: (ChatThread) -> Unit,
    onStartDirectChat: (DirectoryProfile) -> Unit,
    onCreateGroup: (String, List<DirectoryProfile>) -> Unit,
    onTogglePinChat: (ChatThread) -> Unit,
    onStartCall: (calleeId: String, calleeName: String, chatId: String, kind: String) -> Unit,
    onUpdateProfile: (displayName: String, handle: String, statusText: String) -> Unit,
    onSignOut: () -> Unit,
) {
    var showNewGroupDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var chatFilter by remember { mutableStateOf(ChatFilter.ALL) }

    val unreadCount = (chatsState as? UiState.Success)?.data
        ?.count { currentUserId in it.unreadBy } ?: 0

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 700.dp

        val mainContent: @Composable () -> Unit = {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.statusBars,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = when (selectedTab) {
                                        MainTab.CHATS -> "Vesper"
                                        MainTab.CALLS -> "Calls"
                                        MainTab.PEOPLE -> "People"
                                        MainTab.SETTINGS -> "Settings"
                                    },
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = if (selectedTab == MainTab.CHATS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (selectedTab == MainTab.CHATS && unreadCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                    ) {
                                        Text(
                                            text = "$unreadCount",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        },
                        actions = {
                            if (selectedTab == MainTab.CHATS) {
                                IconButton(
                                    onClick = { showNewGroupDialog = true },
                                    modifier = Modifier.testTag("new_group_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GroupAdd,
                                        contentDescription = "New group chat",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            if (selectedTab == MainTab.CHATS || selectedTab == MainTab.PEOPLE) {
                                IconButton(
                                    onClick = {
                                        val self = myProfile ?: DirectoryProfile(
                                            id = currentUserId,
                                            userId = currentUserId,
                                            displayName = "Saved Messages",
                                        )
                                        onStartDirectChat(self)
                                    },
                                    modifier = Modifier.testTag("saved_messages_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = "Saved Messages",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        },
                    )
                },
                floatingActionButton = {
                    if (selectedTab == MainTab.CHATS) {
                        FloatingActionButton(
                            onClick = { onSelectTab(MainTab.PEOPLE) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.testTag("new_chat_fab"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddComment,
                                contentDescription = "Start new conversation",
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!isExpanded) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = tab == selectedTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { onSelectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = tabLabel(tab),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tabLabel(tab),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (selectedTab == MainTab.CHATS || selectedTab == MainTab.PEOPLE) {
                        SearchBarRow(
                            query = searchQuery,
                            placeholder = if (selectedTab == MainTab.CHATS) "Search chats & messages" else "Search people by name or @handle",
                            onQueryChange = { searchQuery = it },
                        )
                    }

                    when (selectedTab) {
                        MainTab.CHATS -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChatFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = chatFilter == filter,
                                        onClick = { chatFilter = filter },
                                        label = { Text(filter.label, style = MaterialTheme.typography.bodySmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}"),
                                    )
                                }
                            }
                            ChatsListPane(
                                currentUserId = currentUserId,
                                state = chatsState,
                                query = searchQuery,
                                filter = chatFilter,
                                onOpenChat = onOpenChat,
                                onTogglePin = onTogglePinChat,
                                onExplorePeople = { onSelectTab(MainTab.PEOPLE) },
                            )
                        }
                        MainTab.CALLS -> CallsHistoryPane(
                            currentUserId = currentUserId,
                            state = callsState,
                            onStartCall = onStartCall,
                        )
                        MainTab.PEOPLE -> PeopleDirectoryPane(
                            currentUserId = currentUserId,
                            state = directoryState,
                            query = searchQuery,
                            onStartDirectChat = onStartDirectChat,
                            onStartCall = { peer, kind ->
                                val sorted = listOf(currentUserId, peer.userId).sorted()
                                val dmId = "dm_${sorted[0]}_${sorted[1]}"
                                onStartDirectChat(peer)
                                onStartCall(peer.userId, peer.displayName, dmId, kind)
                            },
                        )
                        MainTab.SETTINGS -> SettingsPane(
                            myProfile = myProfile,
                            isDarkMode = isDarkMode,
                            showWallpaper = showWallpaper,
                            onToggleDarkMode = onToggleDarkMode,
                            onToggleWallpaper = onToggleWallpaper,
                            onUpdateProfile = onUpdateProfile,
                            onSignOut = onSignOut,
                        )
                    }
                }
            }
        }

        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    Spacer(Modifier.height(12.dp))
                    MainTab.entries.forEach { tab ->
                        val selected = tab == selectedTab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onSelectTab(tab) },
                            icon = { Icon(tabIcon(tab, selected), contentDescription = tabLabel(tab)) },
                            label = { Text(tabLabel(tab)) },
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    mainContent()
                }
            }
        } else {
            mainContent()
        }
    }

    if (showNewGroupDialog) {
        val people = (directoryState as? UiState.Success)?.data
            ?.filter { it.userId != currentUserId }
            .orEmpty()
        NewGroupDialog(
            people = people,
            onDismiss = { showNewGroupDialog = false },
            onCreate = { title, selected ->
                showNewGroupDialog = false
                onCreateGroup(title, selected)
            },
        )
    }
}

private fun tabLabel(tab: MainTab): String = when (tab) {
    MainTab.CHATS -> "Chats"
    MainTab.CALLS -> "Calls"
    MainTab.PEOPLE -> "People"
    MainTab.SETTINGS -> "Settings"
}

private fun tabIcon(tab: MainTab, selected: Boolean) = when (tab) {
    MainTab.CHATS -> if (selected) Icons.AutoMirrored.Rounded.Chat else Icons.Outlined.ChatBubbleOutline
    MainTab.CALLS -> if (selected) Icons.Rounded.Call else Icons.Outlined.Call
    MainTab.PEOPLE -> if (selected) Icons.Rounded.People else Icons.Outlined.Group
    MainTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}

@Composable
private fun SearchBarRow(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingIcon = {
            AnimatedVisibility(visible = query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("search_input"),
    )
}

@Composable
private fun ChatsListPane(
    currentUserId: String,
    state: UiState<List<ChatThread>>,
    query: String,
    filter: ChatFilter,
    onOpenChat: (ChatThread) -> Unit,
    onTogglePin: (ChatThread) -> Unit,
    onExplorePeople: () -> Unit,
) {
    when (state) {
        is UiState.Loading -> CenteredLoader("Syncing conversations...")
        is UiState.Error -> CenteredMessage("Unable to load chats", state.message)
        is UiState.Success -> {
            val filtered = state.data.filter { chat ->
                val matchesQuery = query.isBlank() ||
                    chat.displayTitleFor(currentUserId).contains(query, ignoreCase = true) ||
                    chat.lastMessageText.contains(query, ignoreCase = true)
                val matchesFilter = when (filter) {
                    ChatFilter.ALL -> true
                    ChatFilter.UNREAD -> currentUserId in chat.unreadBy
                    ChatFilter.GROUPS -> chat.type == "group"
                    ChatFilter.PINNED -> currentUserId in chat.pinnedBy
                }
                matchesQuery && matchesFilter
            }
            if (filtered.isEmpty()) {
                EmptyChatsIllustration(
                    message = if (state.data.isEmpty()) {
                        "No conversations yet. Find someone in People or open Saved Messages to test voice notes and files."
                    } else {
                        "No chats match your current filter."
                    },
                    showButton = state.data.isEmpty(),
                    onExplorePeople = onExplorePeople,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    items(filtered, key = { it.id }) { chat ->
                        ChatRowItem(
                            chat = chat,
                            currentUserId = currentUserId,
                            onClick = { onOpenChat(chat) },
                            onTogglePin = { onTogglePin(chat) },
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatRowItem(
    chat: ChatThread,
    currentUserId: String,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val vesperColors = LocalVesperColors.current
    val title = chat.displayTitleFor(currentUserId)
    val isUnread = currentUserId in chat.unreadBy
    val isPinned = currentUserId in chat.pinnedBy
    val isOtherTyping = chat.typingUids.any { it != currentUserId }
    val isMine = chat.lastMessageSenderId == currentUserId

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_row_${chat.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chat.type == "group") {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = "Group avatar",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        } else {
            VesperAvatar(
                name = title,
                photoUrl = chat.peerPhotoFor(currentUserId),
                size = 54.dp,
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatChatListTime(chat.lastMessageAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOtherTyping) {
                    TypingDots(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "typing...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    if (isMine && chat.lastMessageType != "none") {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = "Sent",
                            tint = vesperColors.readTick,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    when (chat.lastMessageType) {
                        "voice" -> {
                            Icon(Icons.Rounded.Mic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                        }
                        "image" -> {
                            Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                        }
                        "file" -> {
                            Icon(Icons.Rounded.AttachFile, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                        }
                        "call" -> {
                            Icon(Icons.Rounded.Call, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                        }
                    }
                    Text(
                        text = chat.lastMessageText.ifBlank { "Tap to start chatting" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUnread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isUnread) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (isPinned) {
                    IconButton(onClick = onTogglePin) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Unpin chat",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (isUnread) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

@Composable
private fun CallsHistoryPane(
    currentUserId: String,
    state: UiState<List<CallSession>>,
    onStartCall: (calleeId: String, calleeName: String, chatId: String, kind: String) -> Unit,
) {
    val vesperColors = LocalVesperColors.current
    when (state) {
        is UiState.Loading -> CenteredLoader("Loading call log...")
        is UiState.Error -> CenteredMessage("Couldn't load calls", state.message)
        is UiState.Success -> {
            if (state.data.isEmpty()) {
                CenteredMessage(
                    title = "No calls yet",
                    subtitle = "Start an encrypted peer-to-peer voice or video call from any chat or the People tab.",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(state.data, key = { it.id }) { call ->
                        val isOutgoing = call.callerId == currentUserId
                        val peerName = call.peerNameFor(currentUserId)
                        val peerId = call.peerIdFor(currentUserId)
                        val isMissed = call.status == "missed" || call.status == "declined"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VesperAvatar(name = peerName, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isMissed) vesperColors.callEnd else MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = when {
                                            isMissed -> Icons.AutoMirrored.Rounded.CallMissed
                                            isOutgoing -> Icons.AutoMirrored.Rounded.CallMade
                                            else -> Icons.AutoMirrored.Rounded.CallReceived
                                        },
                                        contentDescription = null,
                                        tint = if (isMissed) vesperColors.callEnd else vesperColors.callAccept,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    val detail = buildString {
                                        append(if (call.kind == "video") "Video" else "Voice")
                                        append(" · ")
                                        append(formatChatListTime(call.createdAt))
                                        if (call.durationSec > 0) append(" (${formatCallDuration(call.durationSec)})")
                                    }
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onStartCall(peerId, peerName, call.chatId, "voice") },
                                modifier = Modifier.testTag("callback_voice_${call.id}"),
                            ) {
                                Icon(Icons.Rounded.Call, "Voice call $peerName", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(
                                onClick = { onStartCall(peerId, peerName, call.chatId, "video") },
                                modifier = Modifier.testTag("callback_video_${call.id}"),
                            ) {
                                Icon(Icons.Rounded.Videocam, "Video call $peerName", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeopleDirectoryPane(
    currentUserId: String,
    state: UiState<List<DirectoryProfile>>,
    query: String,
    onStartDirectChat: (DirectoryProfile) -> Unit,
    onStartCall: (DirectoryProfile, String) -> Unit,
) {
    when (state) {
        is UiState.Loading -> CenteredLoader("Finding people...")
        is UiState.Error -> CenteredMessage("Couldn't load directory", state.message)
        is UiState.Success -> {
            val filtered = state.data.filter { person ->
                query.isBlank() ||
                    person.displayName.contains(query, ignoreCase = true) ||
                    person.handle.contains(query, ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                CenteredMessage(
                    title = "No matching people",
                    subtitle = "Invite friends to install Vesper and sign in with Google to appear here.",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(filtered, key = { it.userId }) { person ->
                        val isMe = person.userId == currentUserId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onStartDirectChat(person) }
                                .padding(horizontal = 16.dp, vertical = 11.dp)
                                .testTag("person_row_${person.userId}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VesperAvatar(
                                name = person.displayName,
                                photoUrl = person.photoUrl,
                                colorHex = person.avatarColorHex,
                                size = 50.dp,
                                showOnline = true,
                                online = person.online,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMe) "${person.displayName} (You)" else person.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "@${person.handle} · ${person.statusText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!isMe) {
                                IconButton(onClick = { onStartCall(person, "voice") }) {
                                    Icon(Icons.Rounded.Call, "Voice call ${person.displayName}", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onStartCall(person, "video") }) {
                                    Icon(Icons.Rounded.Videocam, "Video call ${person.displayName}", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPane(
    myProfile: DirectoryProfile?,
    isDarkMode: Boolean,
    showWallpaper: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleWallpaper: (Boolean) -> Unit,
    onUpdateProfile: (String, String, String) -> Unit,
    onSignOut: () -> Unit,
) {
    var name by remember(myProfile?.displayName) { mutableStateOf(myProfile?.displayName.orEmpty()) }
    var handle by remember(myProfile?.handle) { mutableStateOf(myProfile?.handle.orEmpty()) }
    var statusText by remember(myProfile?.statusText) { mutableStateOf(myProfile?.statusText.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    VesperAvatar(
                        name = myProfile?.displayName.orEmpty().ifBlank { "Vesper" },
                        photoUrl = myProfile?.photoUrl.orEmpty(),
                        colorHex = myProfile?.avatarColorHex.orEmpty(),
                        size = 64.dp,
                        showOnline = true,
                        online = true,
                    )
                    Column {
                        Text(
                            text = myProfile?.displayName ?: "Your profile",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "@${myProfile?.handle.orEmpty().ifBlank { "loading" }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it },
                    label = { Text("Handle") },
                    prefix = { Text("@") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("profile_handle_input"),
                )
                OutlinedTextField(
                    value = statusText,
                    onValueChange = { statusText = it },
                    label = { Text("Status") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("profile_status_input"),
                )

                Button(
                    onClick = { onUpdateProfile(name, handle, statusText) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_profile_button"),
                ) {
                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save profile")
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.DarkMode, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Dark theme", style = MaterialTheme.typography.bodyLarge)
                            Text("Obsidian slate & mint accent", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(
                        checked = isDarkMode,
                        onCheckedChange = onToggleDarkMode,
                        modifier = Modifier.testTag("dark_mode_switch"),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Wallpaper, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Chat wallpaper", style = MaterialTheme.typography.bodyLarge)
                            Text("Subtle geometric doodle backdrop", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(
                        checked = showWallpaper,
                        onCheckedChange = onToggleWallpaper,
                        modifier = Modifier.testTag("wallpaper_switch"),
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sign_out_button"),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text("Sign out", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun EmptyChatsIllustration(
    message: String,
    showButton: Boolean,
    onExplorePeople: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_empty_chats) else null
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = R.drawable.img_empty_chats,
            contentDescription = "Empty conversations illustration",
            placeholder = previewPainter,
            error = previewPainter,
            modifier = Modifier.size(168.dp).clip(RoundedCornerShape(28.dp)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Start a conversation",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        if (showButton) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onExplorePeople,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp).testTag("empty_browse_people_button"),
            ) {
                Text("Browse People")
            }
        }
    }
}

@Composable
private fun CenteredLoader(label: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CenteredMessage(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NewGroupDialog(
    people: List<DirectoryProfile>,
    onDismiss: () -> Unit,
    onCreate: (String, List<DirectoryProfile>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<DirectoryProfile>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New group chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Group name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("group_name_input"),
                )
                if (people.isEmpty()) {
                    Text(
                        "No other users yet — you can still create a private workspace group!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text("Add members", style = MaterialTheme.typography.labelLarge)
                    Column(modifier = Modifier.height(180.dp).verticalScroll(rememberScrollState())) {
                        people.forEach { person ->
                            val checked = selected.any { it.userId == person.userId }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selected.removeAll { it.userId == person.userId }
                                        else selected.add(person)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(person.displayName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, selected.toList()) },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("create_group_confirm"),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
