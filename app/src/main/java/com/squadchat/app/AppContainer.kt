package com.squadchat.app

import android.content.Context
import com.squadchat.app.core.config.BackendConfig
import com.squadchat.app.core.repository.AuthRepository
import com.squadchat.app.core.repository.ChatRepository
import com.squadchat.app.core.repository.MessageStore
import com.squadchat.app.core.repository.SettingsRepository
import com.squadchat.app.data.JsonFileMessageStore
import com.squadchat.app.data.MockAuthRepository
import com.squadchat.app.data.MockChatRepository
import com.squadchat.app.data.SharedPrefsSettingsRepository
import com.squadchat.app.data.supabase.SupabaseAuthRepository
import com.squadchat.app.data.supabase.SupabaseChatRepository
import com.squadchat.app.data.supabase.SupabaseHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Manual dependency container. One place that chooses the data source:
 * - Supabase repositories when the backend URL and publishable key are present.
 * - Local demo repositories otherwise.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** Long-lived scope for data-layer work. Realtime work stops in stopRealtime(). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val messageStore: MessageStore =
        JsonFileMessageStore(File(appContext.filesDir, "chat_history.json"))

    val authRepository: AuthRepository
    val chatRepository: ChatRepository

    init {
        val supabaseUrl = BackendConfig.supabaseUrl
        val supabaseKey = BackendConfig.supabasePublishableKey
        if (supabaseUrl.isNotBlank() && supabaseKey.isNotBlank()) {
            val http = SupabaseHttp(supabaseUrl, supabaseKey)
            val auth = SupabaseAuthRepository(appContext, http)
            authRepository = auth
            chatRepository = SupabaseChatRepository(http, auth, appScope)
        } else {
            val auth = MockAuthRepository(appContext)
            authRepository = auth
            chatRepository = MockChatRepository(messageStore, auth, appScope)
        }
    }

    val settingsRepository: SettingsRepository = SharedPrefsSettingsRepository(appContext)
}
