package com.chatx.app.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.draw.scale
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
import com.chatx.app.ui.screens.userprofile.UserProfileScreen
import androidx.hilt.navigation.compose.hiltViewModel
import com.chatx.app.data.crypto.DeviceKeysViewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.chatx.app.push.PushRouter

private const val SCREEN_MILLIS = 300
private const val TAB_MILLIS = 200

/** Screens that open on top of the tabs and slide in from the side. */
private fun isDetailScreen(route: String?): Boolean =
    route != null && (route.startsWith("chat/") || route.startsWith("profile/"))

@Composable
fun ChatXNavHost() {
    // Creates and publishes this device's encryption keys once the user is signed in
    hiltViewModel<DeviceKeysViewModel>()
    val navController = rememberNavController()
    val pendingChat by PushRouter.pending.collectAsState()
    LaunchedEffect(pendingChat) {
        pendingChat?.let { (userId, name) ->
            navController.navigate("chat/$userId/${Uri.encode(name)}") { launchSingleTop = true }
            PushRouter.clear()
        }
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    // Hide the bottom tabs inside a chat and on a person's profile page
    val currentRoute = currentDestination?.route.orEmpty()
    val showBottomBar = !currentRoute.startsWith("chat/") && !currentRoute.startsWith("profile/")

    Scaffold(
        bottomBar = {
            // The tab bar slides away when a chat or profile opens, and back when it closes
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(SCREEN_MILLIS)) { it } + fadeIn(tween(SCREEN_MILLIS)),
                exit = slideOutVertically(tween(SCREEN_MILLIS)) { it } + fadeOut(tween(SCREEN_MILLIS))
            ) {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 0.dp
            ) {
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
                        icon = {
                            // The chosen tab grows a little and switches to the filled icon
                            val scale by animateFloatAsState(
                                targetValue = if (selected) 1.15f else 1f,
                                animationSpec = tween(TAB_MILLIS),
                                label = "tab-scale"
                            )
                            Icon(
                                imageVector = if (selected) item.icon else item.outlinedIcon,
                                contentDescription = item.label,
                                modifier = Modifier.scale(scale)
                            )
                        },
                        label = { Text(item.label) }
                    )
                }
            }
            }
        }
    ) { innerPadding: PaddingValues ->
        NavHost(
            navController = navController,
            startDestination = BottomNavItem.Chats.route,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            // Chats and profiles slide in from the side; the tabs fade into each other
            enterTransition = {
                if (isDetailScreen(targetState.destination.route)) {
                    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(SCREEN_MILLIS)) +
                        fadeIn(tween(SCREEN_MILLIS))
                } else {
                    fadeIn(tween(TAB_MILLIS))
                }
            },
            exitTransition = {
                if (isDetailScreen(targetState.destination.route)) {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Start,
                        tween(SCREEN_MILLIS),
                        targetOffset = { it / 4 }
                    ) + fadeOut(tween(SCREEN_MILLIS))
                } else {
                    fadeOut(tween(TAB_MILLIS))
                }
            },
            popEnterTransition = {
                if (isDetailScreen(initialState.destination.route)) {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.End,
                        tween(SCREEN_MILLIS),
                        initialOffset = { it / 4 }
                    ) + fadeIn(tween(SCREEN_MILLIS))
                } else {
                    fadeIn(tween(TAB_MILLIS))
                }
            },
            popExitTransition = {
                if (isDetailScreen(initialState.destination.route)) {
                    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(SCREEN_MILLIS)) +
                        fadeOut(tween(SCREEN_MILLIS))
                } else {
                    fadeOut(tween(TAB_MILLIS))
                }
            }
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
                    onBack = { navController.popBackStack() },
                    onOpenProfile = {
                        entry.arguments?.getString("userId")?.let { navController.navigate("profile/$it") }
                    }
                )
            }
            composable(
                route = "profile/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.StringType })
            ) {
                UserProfileScreen(onBack = { navController.popBackStack() })
            }
            composable(BottomNavItem.Groups.route) { GroupsScreen() }
            composable(BottomNavItem.Channels.route) { ChannelsScreen() }
            composable(BottomNavItem.Calls.route) { CallsScreen() }
            composable(BottomNavItem.Settings.route) { SettingsScreen() }
        }
    }
}
