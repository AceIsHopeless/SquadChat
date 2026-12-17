package com.squadchat.app.core.config

import com.squadchat.app.BuildConfig

/**
 * Read-only backend settings for the Supabase integration.
 *
 * Values come from local.properties or environment variables at build time:
 *   SUPABASE_URL, SUPABASE_ANON_KEY (the publishable client key)
 *
 * Only the public publishable key may be placed in the app. Secret keys
 * (service_role, sb_secret_...) and database credentials must never ship in the APK.
 * When the values are missing, the app falls back to local demo repositories.
 */
object BackendConfig {
    val supabaseUrl: String = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
    val supabasePublishableKey: String = BuildConfig.SUPABASE_ANON_KEY.trim()

    /** Old name kept so existing callers still work. */
    val supabaseAnonKey: String
        get() = supabasePublishableKey

    val isConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && supabasePublishableKey.isNotBlank()
}
