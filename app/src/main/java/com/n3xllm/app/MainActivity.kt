package com.n3xllm.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.n3xllm.app.ui.chat.ChatScreen
import com.n3xllm.app.ui.chat.ChatViewModel
import com.n3xllm.app.ui.models.ModelsScreen
import com.n3xllm.app.ui.models.ModelsViewModel
import com.n3xllm.app.ui.settings.SettingsScreen
import com.n3xllm.app.ui.theme.N3xLlmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as N3xLlmApplication).container

        setContent {
            N3xLlmTheme {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "chat") {
                    composable("chat") {
                        val chatVm: ChatViewModel = viewModel(factory = ChatViewModel.Factory(container))
                        ChatScreen(
                            viewModel = chatVm,
                            onNavigateToModels = { navController.navigate("models") },
                            onNavigateToSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("models") {
                        val modelsVm: ModelsViewModel = viewModel(factory = ModelsViewModel.Factory(container))
                        ModelsScreen(
                            viewModel = modelsVm,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            settingsRepository = container.settingsRepository,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
