package com.chatx.app.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.chatx.app.ui.screens.calls.CallsScreen
import com.chatx.app.ui.screens.channels.ChannelsScreen
import com.chatx.app.ui.screens.chat.ChatScreen
import com.chatx.app.ui.screens.chats.ChatsScreen
import com.chatx.app.ui.screens.groups.GroupsScreen
import com.chatx.app.ui.screens.settings.SettingsScreen

@Composable
fun ChatXNavHost() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    // Hide the bottom tabs inside a chat
    val showBottomBar = currentDestination?.route?.startsWith("chat/") != true

    Scaffold(
        bottomBar = {
            if (showBottomBar) NavigationBar {
                BottomNavItem.entries.filter { it.ready }.forEach { item ->
                    val selected = currentDestination?.hierarchy?.any {
                        it.route == item.route
                    } == true

                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { innerPadding: PaddingValues ->
        NavHost(
            navController = navController,
            startDestination = BottomNavItem.Chats.route,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
        ) {
            composable(BottomNavItem.Chats.route) {
                ChatsScreen(
                    onOpenChat = { userId, name, conversationId ->
                        val base = "chat/$userId/${Uri.encode(name)}"
                        // With a known conversation id the chat opens from saved messages, offline too.
                        navController.navigate(
                            if (conversationId != null) "$base?conversationId=$conversationId" else base
                        )
                    }
                )
            }
            composable(
                route = "chat/{userId}/{name}?conversationId={conversationId}",
                arguments = listOf(
                    navArgument("userId") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType },
                    navArgument("conversationId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                ChatScreen(
                    title = entry.arguments?.getString("name").orEmpty(),
                    onBack = { navController.popBackStack() }
                )
            }
            composable(BottomNavItem.Groups.route) { GroupsScreen() }
            composable(BottomNavItem.Channels.route) { ChannelsScreen() }
            composable(BottomNavItem.Calls.route) { CallsScreen() }
            composable(BottomNavItem.Settings.route) { SettingsScreen() }
        }
    }
}
