# MyMessenger — свой мессенджер на Kotlin + Firebase

Простой, но по-настоящему рабочий мессенджер: регистрация по email, список чатов,
переписка в реальном времени. Использует Firebase, чтобы не поднимать свой сервер.

## Что нужно сделать перед запуском

### 1. Создать проект Firebase
1. Зайди на https://console.firebase.google.com
2. "Add project" → придумай название → создай проект.
3. В проекте нажми "Add app" → Android.
4. Package name укажи ровно такой: `com.example.mymessenger`
5. Скачай файл **google-services.json** и положи его в папку `app/` этого проекта
   (рядом с `build.gradle.kts` внутри app).

### 2. Включить нужные сервисы в консоли Firebase
- **Authentication** → Sign-in method → включи "Email/Password".
- **Firestore Database** → Create database → выбери "Start in test mode" для начала
  (позже нужно будет настроить правила безопасности, см. ниже).
- **Cloud Messaging** уже включён по умолчанию, ничего делать не нужно.

### 3. Правила безопасности Firestore (обязательно перед публикацией!)
В тестовом режиме база открыта для всех — это ок для разработки, но для реального
использования зайди в Firestore → Rules и поставь примерно так:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId} {
      allow read: if request.auth != null;
      allow write: if request.auth != null && request.auth.uid == userId;
    }
    match /chats/{chatId} {
      allow read, write: if request.auth != null &&
        request.auth.uid in resource.data.participants;
      allow create: if request.auth != null;
      match /messages/{messageId} {
        allow read, write: if request.auth != null;
      }
    }
  }
}
```

### 4. Открыть проект
1. Открой Android Studio (Koala или новее) → Open → выбери папку `MyMessenger`.
2. Дай Gradle синхронизироваться (это может занять пару минут в первый раз).
3. Запусти на эмуляторе или телефоне (Run ▶).

## Как это работает
- **AuthScreen** — вход и регистрация через Firebase Auth.
- **ChatListScreen** — показывает список чатов текущего пользователя, можно начать
  новый чат по email собеседника (он должен быть уже зарегистрирован в приложении).
- **ChatScreen** — сообщения в реальном времени через Firestore snapshot listeners:
  как только собеседник отправляет сообщение, оно появляется мгновенно у обоих.
- **MessagingService** — сохраняет FCM-токен устройства, чтобы потом присылать push
  уведомления о новых сообщениях, даже когда приложение свёрнуто.

## Чего пока не хватает (следующие шаги)
- **Push-уведомления о новых сообщениях**, когда приложение закрыто: для этого нужна
  Cloud Function (небольшой код на Node.js в облаке Firebase), которая при добавлении
  нового сообщения в Firestore шлёт push через FCM. Могу написать её отдельно, если
  понадобится.
- **Загрузка фото/файлов** — через Firebase Storage.
- **Групповые чаты** — модель Chat уже поддерживает несколько participants, нужно
  доработать UI создания группы.
- **Иконка приложения** — сейчас используется системная иконка по умолчанию.

Спрашивай, если что-то не соберётся или захочешь добавить любую из этих фич.
