package com.example.mymessenger.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class ChatRepository {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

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

    // ---------- Поиск пользователя по email (чтобы начать чат) ----------

    suspend fun findUserByEmail(email: String): User? {
        val snapshot = db.collection("users")
            .whereEqualTo("email", email)
            .get()
            .await()
        return snapshot.documents.firstOrNull()?.toObject(User::class.java)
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
