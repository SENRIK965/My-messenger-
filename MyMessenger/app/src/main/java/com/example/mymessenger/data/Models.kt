package com.example.mymessenger.data

// Пользователь, хранится в коллекции "users"
data class User(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val fcmToken: String = ""
)

// Чат между двумя (или более) участниками, коллекция "chats"
data class Chat(
    val id: String = "",
    val participants: List<String> = emptyList(),
    val lastMessage: String = "",
    val lastMessageTime: Long = 0L
)

// Сообщение внутри чата, подколлекция "chats/{chatId}/messages"
data class Message(
    val id: String = "",
    val senderId: String = "",
    val text: String = "",
    val timestamp: Long = 0L
)
