package com.chatx.app.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.chatx.app.ui.screens.auth.ForgotPasswordScreen
import com.chatx.app.ui.screens.auth.LoginScreen
import com.chatx.app.ui.screens.auth.NewPasswordScreen
import com.chatx.app.ui.screens.auth.OtpMode
import com.chatx.app.ui.screens.auth.OtpScreen
import com.chatx.app.ui.screens.auth.SignUpScreen

@Composable
fun AuthNavHost() {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = "login") {

        composable("login") {
            LoginScreen(
                onSignUpClick = { navController.navigate("signup") },
                onForgotPasswordClick = { navController.navigate("forgot") }
            )
        }

        composable("signup") {
            SignUpScreen(
                onCodeSent = { email ->
                    navController.navigate("verify_signup/${Uri.encode(email)}")
                },
                onBackToLogin = { navController.popBackStack() }
            )
        }

        composable(
            route = "verify_signup/{email}",
            arguments = listOf(navArgument("email") { type = NavType.StringType })
        ) { entry ->
            OtpScreen(
                email = entry.arguments?.getString("email").orEmpty(),
                mode = OtpMode.SIGNUP,
                onVerified = {},
                onBack = { navController.popBackStack() }
            )
        }

        composable("forgot") {
            ForgotPasswordScreen(
                onCodeSent = { email ->
                    navController.navigate("verify_reset/${Uri.encode(email)}")
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "verify_reset/{email}",
            arguments = listOf(navArgument("email") { type = NavType.StringType })
        ) { entry ->
            OtpScreen(
                email = entry.arguments?.getString("email").orEmpty(),
                mode = OtpMode.RECOVERY,
                onVerified = { navController.navigate("new_password") },
                onBack = { navController.popBackStack() }
            )
        }

        composable("new_password") {
            NewPasswordScreen(
                onCancelled = {
                    navController.navigate("login") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
    }
}
