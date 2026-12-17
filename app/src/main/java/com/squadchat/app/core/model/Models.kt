package com.squadchat.app.core.model

/** Product limits. */
const val MAX_MESSAGE_LENGTH = 300
const val SQUAD_PIN_LENGTH = 4

/** The four friends allowed into the squad. */
val SQUAD_USERNAMES: List<String> = listOf("ace", "looter", "dark", "sankzi")

/** A signed-in squad member, mapped from the future `profiles` table. */
data class User(
    val id: String,
    val username: String,
)

/**
 * One chat message.
 *
 * Field names match the future `messages` table:
 * id, sender_id, content, created_at.
 */
data class Message(
    val id: String,
    val senderId: String,
    val senderUsername: String,
    val content: String,
    val createdAt: Long, // epoch milliseconds (UTC)
    val pending: Boolean = false,
)

enum class ConnectionState {
    CONNECTING,
    ONLINE,
    RECONNECTING,
    OFFLINE,
    ERROR,
}

/**
 * @param isMock true while the local mock repository is in use instead of Supabase.
 * @param detail optional short reason, shown in error banners.
 */
data class ConnectionStatus(
    val state: ConnectionState,
    val isMock: Boolean = false,
    val detail: String? = null,
)

enum class OverlayMode {
    COMPACT,
    EXPANDED,
}

/** Preset overlay positions. Fractions are relative to the free screen area. */
enum class OverlayAnchor(val fx: Float, val fy: Float) {
    TOP_LEFT(0f, 0.12f),
    TOP_RIGHT(1f, 0.12f),
    MIDDLE_LEFT(0f, 0.40f),
    MIDDLE_RIGHT(1f, 0.40f),
    BOTTOM_LEFT(0f, 0.80f),
    BOTTOM_RIGHT(1f, 0.80f);

    val label: String
        get() = when (this) {
            TOP_LEFT -> "Top left"
            TOP_RIGHT -> "Top right"
            MIDDLE_LEFT -> "Middle left"
            MIDDLE_RIGHT -> "Middle right"
            BOTTOM_LEFT -> "Bottom left"
            BOTTOM_RIGHT -> "Bottom right"
        }
}

data class AppSettings(
    val overlayEnabled: Boolean = false,
    val overlayMode: OverlayMode = OverlayMode.COMPACT,
    val displayDurationSec: Int = DEFAULT_DURATION_SEC,
    val overlayOpacity: Float = DEFAULT_OPACITY,
    /** Non-null while the overlay sits on a preset anchor. */
    val anchor: OverlayAnchor? = OverlayAnchor.MIDDLE_LEFT,
    /** Free position as fractions of the free screen area. Used when [anchor] is null. */
    val posX: Float = OverlayAnchor.MIDDLE_LEFT.fx,
    val posY: Float = OverlayAnchor.MIDDLE_LEFT.fy,
) {
    companion object {
        const val MIN_DURATION_SEC = 2
        const val MAX_DURATION_SEC = 20
        const val DEFAULT_DURATION_SEC = 6
        const val MIN_OPACITY = 0.4f
        const val MAX_OPACITY = 1.0f
        const val DEFAULT_OPACITY = 0.85f

        fun anchorFor(anchor: OverlayAnchor): Pair<Float, Float> = anchor.fx to anchor.fy
    }
}
