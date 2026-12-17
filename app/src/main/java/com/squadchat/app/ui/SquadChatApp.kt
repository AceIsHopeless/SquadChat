package com.squadchat.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.squadchat.app.R
import com.squadchat.app.SquadChatApplication
import com.squadchat.app.core.model.User
import com.squadchat.app.core.repository.SessionState
import com.squadchat.app.overlay.OverlayController
import com.squadchat.app.ui.chat.ChatScreen
import com.squadchat.app.ui.chat.ChatViewModel
import com.squadchat.app.ui.components.SquadBackground
import com.squadchat.app.ui.components.SquadLogo
import com.squadchat.app.ui.history.HistoryScreen
import com.squadchat.app.ui.login.LoginScreen
import com.squadchat.app.ui.settings.SettingsScreen
import com.squadchat.app.ui.theme.Lavender
import com.squadchat.app.ui.theme.LavenderMuted
import com.squadchat.app.ui.theme.OutlineSoft
import com.squadchat.app.ui.theme.PrimaryPurple
import com.squadchat.app.ui.theme.PrimaryPurpleLight
import com.squadchat.app.ui.theme.TextPrimary
import com.squadchat.app.ui.util.squadViewModel

@Composable
fun SquadChatApp() {
    val context = LocalContext.current
    val container = (context.applicationContext as SquadChatApplication).container
    val session by container.authRepository.session.collectAsStateWithLifecycle()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()

    // Overlay permission can change while the app is in the background (system settings).
    var overlayPermission by remember { mutableStateOf(OverlayController.canDrawOverlays(context)) }
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayPermission = OverlayController.canDrawOverlays(context)
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Realtime work follows the session.
    LaunchedEffect(session) {
        when (session) {
            is SessionState.SignedIn -> container.chatRepository.startRealtime()
            SessionState.SignedOut -> {
                container.chatRepository.stopRealtime()
                OverlayController.stop(context)
            }
            SessionState.Loading -> Unit
        }
    }

    // Keep the overlay running while it is enabled and allowed. This also retries
    // each time the app comes to the foreground, because Android only allows a
    // foreground-service start while the app is visible.
    LaunchedEffect(session, settings.overlayEnabled, overlayPermission, resumeTick) {
        if (session is SessionState.SignedIn && settings.overlayEnabled && overlayPermission) {
            OverlayController.start(context)
        }
    }

    when (val current = session) {
        is SessionState.SignedIn -> MainScreen(user = current.user)
        SessionState.SignedOut -> LoginScreen()
        SessionState.Loading -> SplashScreen()
    }
}

@Composable
private fun MainScreen(user: User) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val chatViewModel: ChatViewModel = squadViewModel {
        ChatViewModel(it.chatRepository, it.authRepository)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (tab) {
                0 -> ChatScreen(viewModel = chatViewModel)
                1 -> HistoryScreen(currentUserId = user.id)
                else -> SettingsScreen()
            }
        }
        HorizontalDivider(color = OutlineSoft, thickness = 1.dp)
        NavigationBar(
            containerColor = Color(0xFF120B1F),
            tonalElevation = 0.dp,
        ) {
            NavigationBarItem(
                selected = tab == 0,
                onClick = { tab = 0 },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_chat),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = { Text("Chat") },
                colors = navItemColors(),
            )
            NavigationBarItem(
                selected = tab == 1,
                onClick = { tab = 1 },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_history),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = { Text("History") },
                colors = navItemColors(),
            )
            NavigationBarItem(
                selected = tab == 2,
                onClick = { tab = 2 },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = { Text("Settings") },
                colors = navItemColors(),
            )
        }
    }
}

@Composable
private fun navItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = PrimaryPurpleLight,
    selectedTextColor = Lavender,
    indicatorColor = PrimaryPurple.copy(alpha = 0.18f),
    unselectedIconColor = LavenderMuted,
    unselectedTextColor = LavenderMuted,
)

@Composable
private fun SplashScreen() {
    SquadBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            SquadLogo(size = 72.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "SquadChat",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        }
    }
}
