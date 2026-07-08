const functions = require("firebase-functions");
const admin = require("firebase-admin");

admin.initializeApp();

// Срабатывает при создании нового документа в chats/{chatId}/messages/{messageId}
exports.sendMessageNotification = functions.firestore
  .document("chats/{chatId}/messages/{messageId}")
  .onCreate(async (snap, context) => {
    const message = snap.data();
    const { chatId, messageId } = context.params;

    // Защита от повторной отправки, если функция вызовется ещё раз
    if (message.notified) {
      return null;
    }

    // Достаём чат, чтобы понять, кто получатель
    const chatDoc = await admin.firestore().collection("chats").doc(chatId).get();
    const chat = chatDoc.data();
    if (!chat || !Array.isArray(chat.participants)) {
      return null;
    }

    const recipientId = chat.participants.find((id) => id !== message.senderId);
    if (!recipientId) {
      return null;
    }

    // Достаём токен получателя
    const recipientDoc = await admin.firestore().collection("users").doc(recipientId).get();
    const recipient = recipientDoc.data();
    const token = recipient && recipient.fcmToken;
    if (!token) {
      console.log("У получателя нет fcmToken, пуш не отправлен");
      return snap.ref.update({ notified: true });
    }

    // Достаём имя отправителя для заголовка уведомления
    const senderDoc = await admin.firestore().collection("users").doc(message.senderId).get();
    const sender = senderDoc.data();
    const senderName = (sender && sender.displayName) || "Новое сообщение";

    const payload = {
      token: token,
      notification: {
        title: senderName,
        body: message.text || "",
      },
      data: {
        chatId: chatId,
        messageId: messageId,
      },
      android: {
        priority: "high",
      },
    };

    try {
      await admin.messaging().send(payload);
      console.log("Пуш отправлен пользователю", recipientId);
    } catch (error) {
      console.error("Ошибка отправки пуша:", error);
    }

    return snap.ref.update({ notified: true });
  });
