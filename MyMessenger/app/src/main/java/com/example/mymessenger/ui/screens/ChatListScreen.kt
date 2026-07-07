package com.example.mymessenger.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.mymessenger.data.ChatRepository
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    repository: ChatRepository,
    onOpenChat: (chatId: String) -> Unit
) {
    val chats by repository.observeChats().collectAsState(initial = emptyList())
    var showDialog by remember { mutableStateOf(false) }
    var targetEmail by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Чаты") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Новый чат")
            }
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            items(chats) { chat ->
                ListItem(
                    headlineContent = { Text(chat.lastMessage.ifBlank { "Новый чат" }) },
                    supportingContent = { Text(chat.participants.joinToString(", ")) },
                    modifier = Modifier.clickable { onOpenChat(chat.id) }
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
                    Text("Введите email собеседника (он должен быть зарегистрирован)")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = targetEmail,
                        onValueChange = { targetEmail = it },
                        label = { Text("Email") }
                    )
                    errorText?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val user = repository.findUserByEmail(targetEmail.trim())
                        if (user == null) {
                            errorText = "Пользователь не найден"
                        } else {
                            val chatId = repository.getOrCreateChat(user.uid)
                            showDialog = false
                            targetEmail = ""
                            errorText = null
                            onOpenChat(chatId)
                        }
                    }
                }) { Text("Начать") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Отмена") }
            }
        )
    }
}
