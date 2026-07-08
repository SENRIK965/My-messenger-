package com.example.mymessenger.data

// Пользователь
data class User(
    val uid: String = "",
    val email: String = "",

    // Имя, которое пользователь указал
    val displayName: String = "",

    // Фото профиля
    val photoUrl: String = "",

    // Для будущих пушей
    val fcmToken: String = "",

    // Когда был в сети
    val lastSeen: Long = 0L,

    // Онлайн ли сейчас
    val online: Boolean = false,

    // Можно менять позже
    val bio: String = ""
)

// Чат
data class Chat(
    val id: String = "",

    // UID участников
    val participants: List<String> = emptyList(),

    // Последнее сообщение
    val lastMessage: String = "",

    // Время последнего сообщения
    val lastMessageTime: Long = 0L,

    // Кто отправил последнее сообщение
    val lastSenderId: String = "",

    // Сколько непрочитанных у каждого участника: uid -> количество
    val unreadCount: Map<String, Long> = emptyMap()
)

// Сообщение
data class Message(
    val id: String = "",

    val senderId: String = "",

    val text: String = "",

    val timestamp: Long = 0L,

    // Прочитал ли собеседник
    val isRead: Boolean = false,

    // Было ли изменено
    val edited: Boolean = false,

    // Тип сообщения
    // text / image / audio
    val type: String = "text",

    // Ссылка на фото
    val imageUrl: String = "",

    // Ссылка на голосовое сообщение
    val audioUrl: String = "",

    // Длительность голосового сообщения в секундах
    val audioDurationSec: Int = 0
)