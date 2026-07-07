package com.example.mymessenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.mymessenger.data.ChatRepository
import com.example.mymessenger.ui.screens.AuthScreen
import com.example.mymessenger.ui.screens.ChatListScreen
import com.example.mymessenger.ui.screens.ChatScreen
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {

    private val repository = ChatRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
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

    NavHost(navController = navController, startDestination = startDestination) {

        composable("auth") {
            AuthScreen(
                repository = repository,
                onLoggedIn = {
                    navController.navigate("chatList") {
                        popUpTo("auth") { inclusive = true }
                    }
                }
            )
        }

        composable("chatList") {
            ChatListScreen(
                repository = repository,
                onOpenChat = { chatId -> navController.navigate("chat/$chatId") }
            )
        }

        composable("chat/{chatId}") { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: return@composable
            ChatScreen(
                repository = repository,
                chatId = chatId,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
