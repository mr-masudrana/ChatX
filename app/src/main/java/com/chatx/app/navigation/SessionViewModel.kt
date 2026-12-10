package com.chatx.app.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chatx.app.data.auth.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SessionViewModel @Inject constructor(
    repository: AuthRepository
) : ViewModel() {

    val sessionStatus: StateFlow<SessionStatus> = repository.sessionStatus.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SessionStatus.LoadingFromStorage
    )

    val recoveryInProgress: StateFlow<Boolean> = repository.recoveryInProgress
}
