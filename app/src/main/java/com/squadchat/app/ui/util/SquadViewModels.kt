package com.squadchat.app.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.squadchat.app.AppContainer
import com.squadchat.app.SquadChatApplication

/** Creates a ViewModel with the app's manual dependency container. */
@Composable
inline fun <reified VM : ViewModel> squadViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val app = LocalContext.current.applicationContext as SquadChatApplication
    return viewModel(
        key = key,
        factory = viewModelFactory {
            initializer { create(app.container) }
        },
    )
}
