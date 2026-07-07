package com.example.mymessenger.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

// Получает push-уведомления и сохраняет FCM-токен пользователя в Firestore.
// Реальная доставка push-сообщений между устройствами обычно делается через
// облачную функцию (Cloud Function) или свой сервер, который слушает новые
// документы в подколлекции messages и шлёт push через Firebase Admin SDK.
class MessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .update("fcmToken", token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        // Здесь можно показать локальное уведомление (NotificationCompat),
        // если приложение свёрнуто.
    }
}
