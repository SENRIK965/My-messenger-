package com.example.mymessenger

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.mymessenger.data.ChatRepository
import com.example.mymessenger.ui.screens.AuthScreen
import com.example.mymessenger.ui.screens.ChatListScreen
import com.example.mymessenger.ui.screens.ChatScreen
import com.example.mymessenger.ui.screens.ProfileScreen
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val repository = ChatRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val requestPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val context = LocalContext.current
            val darkTheme = isSystemInDarkTheme()

            // На Android 12+ используем динамическую палитру из обоев пользователя,
            // на более старых версиях — просто светлую/тёмную по умолчанию
            val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkTheme) darkColorScheme() else lightColorScheme()
            }

            MaterialTheme(colorScheme = colorScheme) {
                Surface(modifier = Modifier) {
                    AppNavigation(repository)
                }
            }
        }
    }
}

@Composable
fun AppNavigation(repository: ChatRepository) {
    val navController: NavHostController = rememberNavController()
    val startDestination = if (FirebaseAuth.getInstance().currentUser != null) "chatList" else "auth"

    LaunchedEffect(FirebaseAuth.getInstance().currentUser) {
        if (FirebaseAuth.getInstance().currentUser != null) {
            repository.saveFcmToken()
            repository.setOnlineStatus(true)
        }
    }

    // Следим за тем, сворачивается/разворачивается ли приложение,
    // и обновляем статус "в сети" / "был недавно" у текущего пользователя
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> scope.launch { repository.setOnlineStatus(true) }
                Lifecycle.Event.ON_STOP -> scope.launch { repository.setOnlineStatus(false) }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    NavHost(navController = navController, startDestination = startDestination) {

        composable("auth") {
            AuthScreen(
                repository = repository,
                onLoggedIn = {
                    kotlinx.coroutines.MainScope().launch {
                        repository.saveFcmToken()
                        repository.setOnlineStatus(true)
                    }
                    navController.navigate("chatList") {
                        popUpTo("auth") { inclusive = true }
                    }
                }
            )
        }

        composable("chatList") {
            ChatListScreen(
                repository = repository,
                onOpenChat = { chatId, otherUserId ->
                    navController.navigate("chat/$chatId/$otherUserId")
                },
                onOpenProfile = { navController.navigate("profile") }
            )
        }

        composable("chat/{chatId}/{otherUserId}") { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: return@composable
            val otherUserId = backStackEntry.arguments?.getString("otherUserId") ?: return@composable
            ChatScreen(
                repository = repository,
                chatId = chatId,
                otherUserId = otherUserId,
                onBack = { navController.popBackStack() }
            )
        }

        composable("profile") {
            ProfileScreen(
                repository = repository,
                onBack = { navController.popBackStack() },
                onLoggedOut = {
                    navController.navigate("auth") {
                        popUpTo(0)
                    }
                }
            )
        }
    }
}
