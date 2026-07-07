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

    // Живой поток сообщений внутри чата
    fun observeMessages(chatId: String): Flow<List<Message>> = callbackFlow {
        val listener = db.collection("chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, _ ->
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(Message::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                trySend(messages)
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendMessage(chatId: String, text: String) {
        val myId = currentUserId ?: throw IllegalStateException("Не авторизован")
        val timestamp = System.currentTimeMillis()
        val message = Message(senderId = myId, text = text, timestamp = timestamp)

        db.collection("chats").document(chatId)
            .collection("messages")
            .add(message)
            .await()

        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "lastMessage" to text,
                    "lastMessageTime" to timestamp
                )
            )
            .await()
    }
}
