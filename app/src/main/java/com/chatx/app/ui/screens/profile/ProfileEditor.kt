package com.chatx.app.ui.screens.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.Icons
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chatx.app.data.profile.sanitizeUsernameInput
import com.chatx.app.ui.components.AuthButton
import com.chatx.app.ui.components.Avatar
import com.chatx.app.ui.components.AuthTextField

@Composable
fun ProfileEditor(viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()

    // Photo picker: no storage permission is needed
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.onAvatarPicked(uri)
    }
    val choosePhoto = {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            text = "Your profile",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (state.isLoading) {
            CircularProgressIndicator()
        } else {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clickable(enabled = !state.isUploadingAvatar) { choosePhoto() }
            ) {
                Avatar(
                    name = state.displayName.ifBlank { state.username },
                    imageUrl = state.avatarUrl,
                    cacheKey = state.avatarPath,
                    size = 96.dp
                )
                // A small camera badge shows the picture can be changed
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(30.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.CameraAlt,
                        contentDescription = "Change photo",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(
                    visible = state.isUploadingAvatar,
                    modifier = Modifier.align(Alignment.Center),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(40.dp))
                }
            }
            TextButton(onClick = { choosePhoto() }, enabled = !state.isUploadingAvatar) {
                Text(if (state.isUploadingAvatar) "Uploading..." else "Change photo")
            }
            Spacer(modifier = Modifier.height(8.dp))
            AuthTextField(
                value = state.username,
                onValueChange = { viewModel.onUsernameChange(sanitizeUsernameInput(it)) },
                label = "Username (3-20: a-z, 0-9, _)",
                leadingIcon = Icons.Filled.AlternateEmail
            )
            Spacer(modifier = Modifier.height(12.dp))
            AuthTextField(
                value = state.displayName,
                onValueChange = viewModel::onDisplayNameChange,
                label = "Display name",
                leadingIcon = Icons.Filled.Person
            )
            Spacer(modifier = Modifier.height(12.dp))
            AuthTextField(
                value = state.bio,
                onValueChange = viewModel::onBioChange,
                label = "Bio",
                leadingIcon = Icons.Filled.Info
            )
            Spacer(modifier = Modifier.height(20.dp))
            AuthButton(
                text = "Save profile",
                onClick = viewModel::save,
                isLoading = state.isSaving
            )
            state.errorMessage?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
            state.infoMessage?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
