package com.example.mymessenger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mymessenger.data.Chat
import com.example.mymessenger.data.ChatRepository
import com.example.mymessenger.data.User
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    repository: ChatRepository,
    onOpenChat: (chatId: String, otherUserId: String) -> Unit,
    onOpenProfile: () -> Unit
) {
    val chats by repository.observeChats().collectAsState(initial = emptyList())
    val myId = repository.currentUserId
    var showDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<User>>(emptyList()) }
    val scope = rememberCoroutineScope()

    // Кэш "uid собеседника -> его данные", чтобы не дёргать базу на каждую перерисовку
    val otherUserCache = remember { mutableStateMapOf<String, User?>() }

    LaunchedEffect(chats) {
        chats.forEach { chat ->
            val otherId = chat.participants.firstOrNull { it != myId } ?: return@forEach
            if (!otherUserCache.containsKey(otherId)) {
                otherUserCache[otherId] = repository.getUserById(otherId)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Чаты") },
                actions = {
                    IconButton(onClick = onOpenProfile) {
                        Icon(Icons.Default.Person, contentDescription = "Профиль")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Новый чат")
            }
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            items(chats) { chat ->
                val otherId = chat.participants.firstOrNull { it != myId }
                val otherUser = otherId?.let { otherUserCache[it] }
                val unread = chat.unreadCount[myId] ?: 0L

                ChatRow(
                    chat = chat,
                    otherUser = otherUser,
                    unreadCount = unread,
                    onClick = { if (otherId != null) onOpenChat(chat.id, otherId) }
                )
                HorizontalDivider()
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Начать чат") },
            text = {
                Column {
                    Text("Введите email или имя собеседника")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            scope.launch {
                                searchResults = repository.searchUsers(it)
                            }
                        },
                        label = { Text("Email или имя") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    searchResults.forEach { user ->
                        ListItem(
                            headlineContent = { Text(user.displayName.ifBlank { user.email }) },
                            supportingContent = { Text(user.email) },
                            leadingContent = { UserAvatar(name = user.displayName.ifBlank { user.email }, photoUrl = user.photoUrl, size = 36.dp) },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    val chatId = repository.getOrCreateChat(user.uid)
                                    showDialog = false
                                    searchQuery = ""
                                    searchResults = emptyList()
                                    onOpenChat(chatId, user.uid)
                                }
                            }
                        )
                    }
                    if (searchQuery.isNotBlank() && searchResults.isEmpty()) {
                        Text("Никого не нашлось", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Закрыть") }
            }
        )
    }
}

@Composable
private fun ChatRow(
    chat: Chat,
    otherUser: User?,
    unreadCount: Long,
    onClick: () -> Unit
) {
    val name = otherUser?.displayName?.ifBlank { otherUser.email } ?: "Загрузка..."

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            UserAvatar(name = name, photoUrl = otherUser?.photoUrl, size = 52.dp)
            if (otherUser?.online == true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4CAF50))
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = chat.lastMessage.ifBlank { "Начните переписку" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            if (chat.lastMessageTime > 0) {
                Text(
                    text = formatTime(chat.lastMessageTime),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (unreadCount > 0) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

// Показывает настоящее фото пользователя, если оно есть, иначе — цветную заглушку с буквой
@Composable
fun UserAvatar(name: String, photoUrl: String?, size: androidx.compose.ui.unit.Dp) {
    if (!photoUrl.isNullOrBlank()) {
        coil.compose.AsyncImage(
            model = photoUrl,
            contentDescription = "Аватар",
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        InitialAvatar(name = name, size = size)
    }
}

// Круглый аватар-заглушка с первой буквой имени — используется, пока нет настоящих фото
@Composable
fun InitialAvatar(name: String, size: androidx.compose.ui.unit.Dp) {
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColorFor(name)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = letter, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

// Стабильный цвет аватара, вычисленный из имени — у одного и того же человека всегда одинаковый цвет
private fun avatarColorFor(name: String): Color {
    val palette = listOf(
        Color(0xFFE57373), Color(0xFF64B5F6), Color(0xFF81C784),
        Color(0xFFFFB74D), Color(0xFFBA68C8), Color(0xFF4DB6AC)
    )
    val index = (name.hashCode().let { if (it < 0) -it else it }) % palette.size
    return palette[index]
}

fun formatTime(timestampMillis: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    return if (now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) &&
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    ) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMillis))
    } else {
        SimpleDateFormat("dd.MM", Locale.getDefault()).format(Date(timestampMillis))
    }
}
