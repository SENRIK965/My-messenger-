package com.example.mymessenger.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.mymessenger.data.ChatRepository
import com.example.mymessenger.data.Message
import com.example.mymessenger.data.User
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    repository: ChatRepository,
    chatId: String,
    otherUserId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val messages by repository.observeMessages(chatId).collectAsState(initial = emptyList())
    val otherUser by repository.observeUser(otherUserId).collectAsState(initial = null)
    var input by remember { mutableStateOf("") }
    val myId = repository.currentUserId
    val scope = rememberCoroutineScope()

    var selectedMessage by remember { mutableStateOf<Message?>(null) }
    var editingMessage by remember { mutableStateOf<Message?>(null) }
    var editText by remember { mutableStateOf("") }
    // Картинка, открытая на весь экран (или null, если ничего не открыто)
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }

    // --- Запись голосовых сообщений ---
    var isRecording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableStateOf(0) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecording(context) { file, rec ->
                recordingFile = file
                recorder = rec
                isRecording = true
                recordSeconds = 0
            }
        }
    }

    // Счётчик секунд записи, пока идёт запись
    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1000)
            recordSeconds++
        }
    }

    // --- Выбор фото из галереи (системный Photo Picker — без запроса разрешений) ---
    val imagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch { repository.sendImageMessage(context, chatId, uri) }
        }
    }

    LaunchedEffect(chatId, messages.size) {
        repository.markChatAsRead(chatId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(otherUser?.displayName?.ifBlank { otherUser?.email ?: "Чат" } ?: "Чат")
                        Text(
                            text = statusText(otherUser),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isRecording) {
                    // Пока идёт запись — показываем таймер вместо поля ввода
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = Color.Red)
                        Spacer(Modifier.width(8.dp))
                        Text("Запись... ${recordSeconds}с")
                    }
                    IconButton(onClick = {
                        stopRecording(recorder)
                        val finishedFile = recordingFile
                        isRecording = false
                        recorder = null
                        if (finishedFile != null && recordSeconds > 0) {
                            val duration = recordSeconds
                            scope.launch {
                                repository.sendVoiceMessage(chatId, Uri.fromFile(finishedFile), duration)
                            }
                        }
                    }) {
                        Icon(Icons.Default.Stop, contentDescription = "Остановить запись", tint = Color.Red)
                    }
                } else {
                    IconButton(onClick = {
                        imagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = "Прикрепить фото")
                    }

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Сообщение...") }
                    )
                    Spacer(Modifier.width(4.dp))

                    if (input.isBlank()) {
                        IconButton(onClick = {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED

                            if (hasPermission) {
                                startRecording(context) { file, rec ->
                                    recordingFile = file
                                    recorder = rec
                                    isRecording = true
                                    recordSeconds = 0
                                }
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }) {
                            Icon(Icons.Default.Mic, contentDescription = "Голосовое сообщение")
                        }
                    } else {
                        IconButton(onClick = {
                            val text = input.trim()
                            if (text.isNotEmpty()) {
                                scope.launch { repository.sendMessage(chatId, text) }
                                input = ""
                            }
                        }) {
                            Icon(Icons.Default.Send, contentDescription = "Отправить")
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 8.dp)
        ) {
            items(messages) { message ->
                val isMine = message.senderId == myId
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = if (isMine) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .combinedClickable(
                                onClick = {
                                    if (message.type == "image" && message.imageUrl.isNotBlank()) {
                                        fullscreenImageUrl = message.imageUrl
                                    }
                                },
                                onLongClick = { if (isMine) selectedMessage = message }
                            )
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            when (message.type) {
                                "image" -> AsyncImage(
                                    model = message.imageUrl,
                                    contentDescription = "Фото",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(200.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                "audio" -> VoiceMessageBubble(
                                    url = message.audioUrl,
                                    durationSec = message.audioDurationSec
                                )
                                else -> Text(text = message.text)
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (message.edited) {
                                    Text(
                                        text = "изменено ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isMine) {
                                    Text(
                                        text = if (message.isRead) "✓✓" else "✓",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (message.isRead) Color(0xFF4FC3F7)
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Полноэкранный просмотр фото
    fullscreenImageUrl?.let { url ->
        Dialog(onDismissRequest = { fullscreenImageUrl = null }) {
            AsyncImage(
                model = url,
                contentDescription = "Фото на весь экран",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = { fullscreenImageUrl = null }, onLongClick = {})
            )
        }
    }

    selectedMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { selectedMessage = null },
            title = { Text("Сообщение") },
            text = { Text("Что сделать с этим сообщением?") },
            confirmButton = {
                Column {
                    if (msg.type == "text") {
                        TextButton(onClick = {
                            editingMessage = msg
                            editText = msg.text
                            selectedMessage = null
                        }) { Text("Изменить") }
                    }

                    TextButton(onClick = {
                        scope.launch { repository.deleteMessageForEveryone(chatId, msg.id) }
                        selectedMessage = null
                    }) { Text("Удалить у всех") }

                    TextButton(onClick = {
                        scope.launch { repository.deleteMessageForMe(chatId, msg.id) }
                        selectedMessage = null
                    }) { Text("Удалить у себя") }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedMessage = null }) { Text("Отмена") }
            }
        )
    }

    editingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Изменить сообщение") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newText = editText.trim()
                    if (newText.isNotEmpty()) {
                        scope.launch { repository.editMessage(chatId, msg.id, newText) }
                    }
                    editingMessage = null
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Отмена") }
            }
        )
    }
}

// Пузырь с голосовым сообщением: кнопка play/pause + длительность
@Composable
private fun VoiceMessageBubble(url: String, durationSec: Int) {
    var isPlaying by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(url) {
        onDispose {
            player?.release()
            player = null
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = {
            if (isPlaying) {
                player?.pause()
                isPlaying = false
            } else {
                if (player == null) {
                    player = MediaPlayer().apply {
                        setDataSource(url)
                        setOnCompletionListener { isPlaying = false }
                        setOnPreparedListener { start() }
                        prepareAsync()
                    }
                } else {
                    player?.start()
                }
                isPlaying = true
            }
        }) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Пауза" else "Слушать"
            )
        }
        val minutes = durationSec / 60
        val seconds = durationSec % 60
        Text(String.format("%d:%02d", minutes, seconds))
    }
}

// Начинает запись голосового сообщения в файл во временной папке приложения
private fun startRecording(
    context: android.content.Context,
    onStarted: (File, MediaRecorder) -> Unit
) {
    val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
    @Suppress("DEPRECATION")
    val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
    } else {
        MediaRecorder()
    }
    try {
        recorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        onStarted(file, recorder)
    } catch (_: Exception) {
        // Если запись не удалось начать (например, микрофон занят) — просто ничего не делаем
    }
}

// Останавливает текущую запись
private fun stopRecording(recorder: MediaRecorder?) {
    try {
        recorder?.stop()
        recorder?.release()
    } catch (_: Exception) {
        // Игнорируем — например, если запись была слишком короткой
    }
}

private fun statusText(user: User?): String {
    if (user == null) return ""
    if (user.online) return "в сети"
    if (user.lastSeen <= 0) return ""

    val diffMinutes = (System.currentTimeMillis() - user.lastSeen) / 60000
    return when {
        diffMinutes < 1 -> "был(а) только что"
        diffMinutes < 60 -> "был(а) $diffMinutes мин назад"
        diffMinutes < 24 * 60 -> "был(а) сегодня в " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(user.lastSeen))
        else -> "был(а) " + SimpleDateFormat("dd.MM в HH:mm", Locale.getDefault()).format(Date(user.lastSeen))
    }
}
