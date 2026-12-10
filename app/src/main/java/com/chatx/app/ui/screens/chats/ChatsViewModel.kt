package com.chatx.app.ui.screens.chats

import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

data class ChatsUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class ChatsViewModel @Inject constructor() : BaseViewModel<ChatsUiState>(ChatsUiState())
