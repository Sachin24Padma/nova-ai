package com.nova.ai.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nova.ai.ui.screens.AgentsScreen
import com.nova.ai.ui.screens.AutomationsScreen
import com.nova.ai.ui.screens.ChatScreen
import com.nova.ai.ui.screens.DocumentsScreen
import com.nova.ai.ui.screens.HistoryScreen
import com.nova.ai.ui.screens.HomeScreen
import com.nova.ai.ui.screens.LogsScreen
import com.nova.ai.ui.screens.MemoryScreen
import com.nova.ai.ui.screens.ModelsScreen
import com.nova.ai.ui.screens.NotesScreen
import com.nova.ai.ui.screens.PermissionsScreen
import com.nova.ai.ui.screens.SettingsScreen
import com.nova.ai.ui.screens.TasksScreen
import com.nova.ai.ui.screens.ToolsScreen
import com.nova.ai.ui.screens.VoiceScreen
import com.nova.ai.ui.screens.WorkflowEditorScreen
import com.nova.ai.ui.theme.LocalNovaAccent

object Routes {
    const val HOME = "home"
    const val CHAT = "chat/{conversationId}?prefill={prefill}"
    const val HISTORY = "history"
    const val VOICE = "voice"
    const val AUTOMATIONS = "automations"
    const val WORKFLOW = "workflow/{workflowId}?template={template}"
    const val TOOLS = "tools"
    const val NOTES = "notes"
    const val TASKS = "tasks"
    const val DOCUMENTS = "documents"
    const val MEMORY = "memory"
    const val SETTINGS = "settings"
    const val MODELS = "models"
    const val PERMISSIONS = "permissions"
    const val LOGS = "logs"
    const val AGENTS = "agents"

    fun chat(id: Long = -1L, prefill: String? = null) = "chat/$id" + (prefill?.let { "?prefill=${Uri.encode(it)}" } ?: "")
    fun workflow(id: Long = 0L, template: Int = -1) = "workflow/$id?template=$template"

    /** Screens that show the floating "Ask NOVA" button. */
    val withFab = setOf(HOME, AUTOMATIONS, TOOLS, NOTES, TASKS, DOCUMENTS, MEMORY, AGENTS, LOGS)
}

fun NavHostController.go(route: String) = navigate(route) { launchSingleTop = true }

@Composable
fun NovaNavHost(
    pendingRoute: String?,
    onRouteConsumed: () -> Unit,
    sharedText: String?,
    onSharedConsumed: () -> Unit,
) {
    val nav = rememberNavController()
    val back = nav.currentBackStackEntryAsState().value
    val current = back?.destination?.route

    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            val target = when (route) {
                "chat_new" -> Routes.chat()
                else -> route
            }
            runCatching { nav.go(target) }
            onRouteConsumed()
        }
    }
    LaunchedEffect(sharedText) {
        sharedText?.let {
            nav.go(Routes.chat(prefill = it.take(4000)))
            onSharedConsumed()
        }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            enterTransition = { fadeIn() + slideInHorizontally { it / 12 } },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() + slideOutHorizontally { it / 12 } },
        ) {
            composable(Routes.HOME) {
                HomeScreen(onNavigate = { nav.go(it) })
            }
            composable(
                Routes.CHAT,
                arguments = listOf(
                    navArgument("conversationId") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("prefill") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) {
                ChatScreen(onBack = { nav.popBackStack() }, onOpenHistory = { nav.go(Routes.HISTORY) }, onOpenModels = { nav.go(Routes.MODELS) })
            }
            composable(Routes.HISTORY) {
                HistoryScreen(onBack = { nav.popBackStack() }, onOpen = { id -> nav.go(Routes.chat(id)) })
            }
            composable(Routes.VOICE, arguments = listOf(navArgument("conversationId") { type = NavType.LongType; defaultValue = -2L })) {
                VoiceScreen(onBack = { nav.popBackStack() }, onNavigate = { route -> nav.go(if (route == "chat_new") Routes.chat() else route) })
            }
            composable(Routes.AUTOMATIONS) {
                AutomationsScreen(onBack = { nav.popBackStack() }, onEdit = { id, template -> nav.go(Routes.workflow(id, template)) })
            }
            composable(
                Routes.WORKFLOW,
                arguments = listOf(
                    navArgument("workflowId") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("template") { type = NavType.IntType; defaultValue = -1 },
                ),
            ) {
                WorkflowEditorScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.TOOLS) { ToolsScreen(onBack = { nav.popBackStack() }, onNavigate = { nav.go(it) }) }
            composable(Routes.NOTES) { NotesScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.TASKS) { TasksScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.DOCUMENTS) { DocumentsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.MEMORY) { MemoryScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }, onNavigate = { nav.go(it) }) }
            composable(Routes.MODELS) { ModelsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.PERMISSIONS) { PermissionsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.LOGS) { LogsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.AGENTS) { AgentsScreen(onBack = { nav.popBackStack() }) }
        }

        AnimatedVisibility(
            visible = current in Routes.withFab,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        ) {
            AskNovaButton(onClick = { nav.go(Routes.chat()) }, onLongClick = { nav.go(Routes.VOICE) })
        }
    }
}

/** Floating assistant button: tap for chat, long-press for voice. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AskNovaButton(onClick: () -> Unit, onLongClick: () -> Unit) {
    val accent = LocalNovaAccent.current
    Row(
        Modifier
            .shadow(16.dp, RoundedCornerShape(28.dp), ambientColor = accent.primary, spotColor = accent.primary)
            .clip(RoundedCornerShape(28.dp))
            .background(accent.gradient)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onClickLabel = "Ask NOVA", onLongClickLabel = "Voice assistant")
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.AutoAwesome, null, tint = Color(0xFF0B0B14))
        Text("Ask NOVA", color = Color(0xFF0B0B14), modifier = Modifier.padding(start = 8.dp))
    }
}
