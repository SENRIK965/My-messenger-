package com.example.mymessenger.data

import android.content.Context
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

class ChatRepository {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val httpClient = OkHttpClient()

    val currentUserId: String?
        get() = auth.currentUser?.uid

    // ---------- Аутентификация ----------

    suspend fun register(email: String, password: String, displayName: String): Result<String> {
        return try {
            val result = auth.createUserWithEmailAndPassword(email, password).await()
            val uid = result.user?.uid ?: throw IllegalStateException("Нет UID")
            val user = User(uid = uid, email = email, displayName = displayName)
            db.collection("users").document(uid).set(user).await()
            Result.success(uid)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun login(email: String, password: String): Result<String> {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            Result.success(result.user?.uid ?: "")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun logout() = auth.signOut()

    // Сохраняет текущий FCM-токен устройства в документ пользователя
    suspend fun saveFcmToken() {
        val uid = currentUserId ?: return
        val token = com.google.firebase.messaging.FirebaseMessaging.getInstance().token.await()
        db.collection("users").document(uid).update("fcmToken", token).await()
    }

    // Меняет отображаемое имя текущего пользователя
    suspend fun updateDisplayName(newName: String): Result<Unit> {
        return try {
            val uid = currentUserId ?: throw IllegalStateException("Не авторизован")
            db.collection("users").document(uid).update("displayName", newName).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Ставит "в сети" / "не в сети" + время последнего захода.
    // Вызывается при сворачивании/разворачивании приложения.
    suspend fun setOnlineStatus(online: Boolean) {
        val uid = currentUserId ?: return
        try {
            db.collection("users").document(uid).update(
                mapOf(
                    "online" to online,
                    "lastSeen" to System.currentTimeMillis()
                )
            ).await()
        } catch (_: Exception) {
            // Если запрос не успел уйти (например, приложение закрывается) — просто игнорируем
        }
    }

    // Разовое получение данных пользователя по UID (для отображения имени собеседника)
    suspend fun getUserById(uid: String): User? {
        return try {
            db.collection("users").document(uid).get().await().toObject(User::class.java)
        } catch (e: Exception) {
            null
        }
    }

    // Живой поток данных пользователя (нужен, чтобы статус "в сети" обновлялся сам собой)
    fun observeUser(uid: String): Flow<User?> = callbackFlow {
        val listener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, _ ->
                trySend(snapshot?.toObject(User::class.java))
            }
        awaitClose { listener.remove() }
    }

    // ---------- Поиск пользователя (по email или по имени) ----------

    suspend fun findUserByEmail(email: String): User? {
        val snapshot = db.collection("users")
            .whereEqualTo("email", email)
            .get()
            .await()
        return snapshot.documents.firstOrNull()?.toObject(User::class.java)
    }

    // Ищет пользователей по email (точное совпадение) ИЛИ по началу имени (регистр учитывается).
    // Firestore не умеет искать "содержит подстроку" напрямую, поэтому для поиска по имени
    // используется приём с диапазоном: все имена, которые начинаются с введённого текста.
    suspend fun searchUsers(query: String): List<User> {
        val myId = currentUserId
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val results = LinkedHashMap<String, User>()

        // 1. Точное совпадение по email
        db.collection("users")
            .whereEqualTo("email", trimmed)
            .get()
            .await()
            .documents
            .forEach { doc ->
                doc.toObject(User::class.java)?.let { results[it.uid] = it }
            }

        // 2. Поиск по имени, начинающемуся с введённого текста
        val nameEnd = trimmed + "\uf8ff" // символ с максимальным код-поинтом — трюк для "начинается с"
        db.collection("users")
            .orderBy("displayName")
            .whereGreaterThanOrEqualTo("displayName", trimmed)
            .whereLessThanOrEqualTo("displayName", nameEnd)
            .get()
            .await()
            .documents
            .forEach { doc ->
                doc.toObject(User::class.java)?.let { results[it.uid] = it }
            }

        return results.values.filter { it.uid != myId }
    }

    // ---------- Чаты ----------

    // Создаёт чат с другим пользователем, если такого ещё нет, и возвращает его id
    suspend fun getOrCreateChat(otherUserId: String): String {
        val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
        val existing = db.collection("chats")
            .whereArrayContains("participants", myId)
            .get()
            .await()
            .documents
            .firstOrNull { doc ->
                val participants = doc.get("participants") as? List<*>
                participants?.contains(otherUserId) == true
            }

        if (existing != null) return existing.id

        val newChat = hashMapOf(
            "participants" to listOf(myId, otherUserId),
            "lastMessage" to "",
            "lastMessageTime" to 0L
        )
        val ref = db.collection("chats").add(newChat).await()
        return ref.id
    }

    // Живой поток списка чатов текущего пользователя
    fun observeChats(): Flow<List<Chat>> = callbackFlow {
        val myId = currentUserId
        if (myId == null) {
            close()
            return@callbackFlow
        }
        val listener = db.collection("chats")
            .whereArrayContains("participants", myId)
            .orderBy("lastMessageTime", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, _ ->
                val chats = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(Chat::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                trySend(chats)
            }
        awaitClose { listener.remove() }
    }

    // Живой поток сообщений внутри чата (с фильтрацией удаленных у себя)
    fun observeMessages(chatId: String): Flow<List<Message>> = callbackFlow {
        val myId = currentUserId
        val listener = db.collection("chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, _ ->
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    val message = doc.toObject(Message::class.java)?.copy(id = doc.id)
                    
                    // Вытаскиваем список тех, кто удалил сообщение
                    val deletedBy = doc.get("deletedBy") as? List<*>
                    
                    // Если мой ID есть в списке deletedBy, то это сообщение мы НЕ возвращаем (скрываем)
                    if (deletedBy?.contains(myId) == true) null else message
                } ?: emptyList()
                trySend(messages)
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendMessage(chatId: String, text: String) {
        val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
        val message = Message(senderId = myId, text = text, timestamp = System.currentTimeMillis())
        pushMessageAndUpdateChat(chatId, message, previewText = text)
    }

    // Загружает фото в Cloudinary и отправляет сообщение-картинку
    suspend fun sendImageMessage(context: Context, chatId: String, imageUri: Uri) {
        val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
        val bytes = readBytes(context, imageUri)
        val downloadUrl = uploadToSupabase(bytes, extension = "jpg", resourceType = "image")

        val message = Message(
            senderId = myId,
            timestamp = System.currentTimeMillis(),
            type = "image",
            imageUrl = downloadUrl
        )
        pushMessageAndUpdateChat(chatId, message, previewText = "\uD83D\uDCF7 Фото")
    }

    // Загружает голосовое сообщение (локальный файл, записанный MediaRecorder-ом) в Cloudinary
    suspend fun sendVoiceMessage(chatId: String, localFileUri: Uri, durationSeconds: Int) {
        val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
        val path = localFileUri.path ?: throw IllegalStateException("Файл записи не найден")
        val bytes = File(path).readBytes()
        // Cloudinary хранит любое аудио/видео под типом ресурса "video" — так у них устроено API
        val downloadUrl = uploadToSupabase(bytes, extension = "m4a", resourceType = "video")

        val message = Message(
            senderId = myId,
            timestamp = System.currentTimeMillis(),
            type = "audio",
            audioUrl = downloadUrl,
            audioDurationSec = durationSeconds
        )
        pushMessageAndUpdateChat(chatId, message, previewText = "\uD83C\uDFA4 Голосовое сообщение")
    }

    // Загружает новую аватарку в Cloudinary и сохраняет ссылку в профиле пользователя
    suspend fun uploadAvatar(context: Context, imageUri: Uri): Result<String> {
        return try {
            val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
            val bytes = readBytes(context, imageUri)
            val downloadUrl = uploadToSupabase(bytes, extension = "jpg", resourceType = "image")
            db.collection("users").document(myId).update("photoUrl", downloadUrl).await()
            Result.success(downloadUrl)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Читает содержимое файла по content:// ссылке (например, из галереи) в массив байт
    private fun readBytes(context: Context, uri: Uri): ByteArray {
        context.contentResolver.openInputStream(uri).use { input ->
            return input?.readBytes() ?: throw IllegalStateException("Не удалось прочитать файл")
        }
    }

    // Загружает файл в Supabase Storage через обычный HTTP-запрос и возвращает публичную ссылку.
    // resourceType: "image" для фото, "video" для аудио/голосовых (используется только для выбора Content-Type)
    private suspend fun uploadToSupabase(bytes: ByteArray, extension: String, resourceType: String): String =
        withContext(Dispatchers.IO) {
            if (SupabaseConfig.SUPABASE_URL.startsWith("ВПИШИ")) {
                throw IllegalStateException(
                    "Supabase не настроен. Заполни SupabaseConfig.kt своими данными из supabase.com"
                )
            }

            val contentType = when (resourceType) {
                "image" -> "image/jpeg"
                else -> "audio/m4a"
            }
            val mediaType = contentType.toMediaType()
            val fileName = "${java.util.UUID.randomUUID()}.$extension"
            val requestBody = bytes.toRequestBody(mediaType)

            val request = Request.Builder()
                .url("${SupabaseConfig.SUPABASE_URL}/storage/v1/object/${SupabaseConfig.BUCKET}/$fileName")
                .header("apikey", SupabaseConfig.SUPABASE_ANON_KEY)
                .header("Authorization", "Bearer ${SupabaseConfig.SUPABASE_ANON_KEY}")
                .header("Content-Type", contentType)
                .post(requestBody)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    throw IllegalStateException("Ошибка загрузки в Supabase: $bodyText")
                }
                "${SupabaseConfig.SUPABASE_URL}/storage/v1/object/public/${SupabaseConfig.BUCKET}/$fileName"
            }
        }

    // Общая часть отправки любого сообщения: сохранить его и обновить карточку чата
    // (последнее сообщение, время, счётчик непрочитанных у собеседника)
    private suspend fun pushMessageAndUpdateChat(chatId: String, message: Message, previewText: String) {
        val myId = currentUserId ?: throw IllegalStateException("Не авторизован")

        db.collection("chats").document(chatId)
            .collection("messages")
            .add(message)
            .await()

        val chatDoc = db.collection("chats").document(chatId).get().await()
        val participants = chatDoc.get("participants") as? List<*>
        val recipientId = participants?.firstOrNull { it != myId } as? String

        val updates = mutableMapOf<String, Any>(
            "lastMessage" to previewText,
            "lastMessageTime" to message.timestamp,
            "lastSenderId" to myId
        )
        if (recipientId != null) {
            updates["unreadCount.$recipientId"] =
                com.google.firebase.firestore.FieldValue.increment(1)
        }

        db.collection("chats").document(chatId).update(updates).await()
    }

    // Помечает все чужие сообщения в чате прочитанными и обнуляет счётчик непрочитанных у себя
    suspend fun markChatAsRead(chatId: String) {
        val myId = currentUserId ?: return
        try {
            db.collection("chats").document(chatId)
                .update("unreadCount.$myId", 0L)
                .await()

            val unread = db.collection("chats").document(chatId)
                .collection("messages")
                .whereEqualTo("isRead", false)
                .get()
                .await()

            unread.documents
                .filter { it.getString("senderId") != myId }
                .forEach { doc ->
                    doc.reference.update("isRead", true)
                }
        } catch (_: Exception) {
            // Не критично, если не получилось — просто попробуем в следующий раз
        }
    }

    // ---------- Редактирование и удаление сообщений ----------

    // 1. Редактирование сообщения у всех
    suspend fun editMessage(chatId: String, messageId: String, newText: String): Result<Unit> {
        return try {
            val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
            
            val messageDoc = db.collection("chats").document(chatId)
                .collection("messages").document(messageId).get().await()
                
            if (messageDoc.getString("senderId") != myId) {
                throw IllegalStateException("Нельзя редактировать чужие сообщения")
            }

            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to newText,
                        "edited" to true
                    )
                ).await()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // 2. Удаление сообщения У ВСЕХ
    suspend fun deleteMessageForEveryone(chatId: String, messageId: String): Result<Unit> {
        return try {
            val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
            
            val messageRef = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                
            val messageDoc = messageRef.get().await()
            if (messageDoc.getString("senderId") != myId) {
                throw IllegalStateException("Удалить у всех можно только свое сообщение")
            }

            messageRef.delete().await()
            db.collection("chats").document(chatId).update("lastMessage", "Сообщение удалено").await()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // 3. Удаление сообщения У СЕБЯ (Локально)
    suspend fun deleteMessageForMe(chatId: String, messageId: String): Result<Unit> {
        return try {
            val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
            
            val messageRef = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
            
            messageRef.update(
                "deletedBy", com.google.firebase.firestore.FieldValue.arrayUnion(myId)
            ).await()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
