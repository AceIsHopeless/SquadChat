package com.squadchat.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.squadchat.app.BuildConfig
import com.squadchat.app.core.config.BackendConfig
import com.squadchat.app.core.model.AppSettings
import com.squadchat.app.core.model.OverlayAnchor
import com.squadchat.app.core.model.OverlayMode
import com.squadchat.app.overlay.OverlayController
import com.squadchat.app.ui.components.SquadBackground
import com.squadchat.app.ui.components.SquadCard
import com.squadchat.app.ui.theme.CardDark
import com.squadchat.app.ui.theme.CardElevated
import com.squadchat.app.ui.theme.ErrorRed
import com.squadchat.app.ui.theme.Lavender
import com.squadchat.app.ui.theme.LavenderMuted
import com.squadchat.app.ui.theme.OutlinePurple
import com.squadchat.app.ui.theme.OutlineSoft
import com.squadchat.app.ui.theme.PrimaryPurple
import com.squadchat.app.ui.theme.PrimaryPurpleDark
import com.squadchat.app.ui.theme.PrimaryPurpleDeep
import com.squadchat.app.ui.theme.PrimaryPurpleLight
import com.squadchat.app.ui.theme.TextPrimary
import com.squadchat.app.ui.theme.WarnAmber
import com.squadchat.app.ui.util.squadViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
) {
    val viewModel: SettingsViewModel = squadViewModel {
        SettingsViewModel(it.settingsRepository, it.authRepository)
    }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val username by viewModel.username.collectAsStateWithLifecycle()
    val loggingOut by viewModel.loggingOut.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var hasOverlayPermission by remember { mutableStateOf(OverlayController.canDrawOverlays(context)) }
    var pendingEnable by rememberSaveable { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* The overlay still works if the user declines; the notification just stays hidden. */ }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            try {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: Exception) {
            }
        }
    }

    fun requestOverlayPermission() {
        pendingEnable = true
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                )
            )
        } catch (_: Exception) {
            // Some devices do not have this screen; user can grant it from system settings.
        }
    }

    fun enableOverlay() {
        if (OverlayController.canDrawOverlays(context)) {
            hasOverlayPermission = true
            requestNotificationPermissionIfNeeded()
            viewModel.setOverlayEnabled(true)
            OverlayController.start(context)
        } else {
            requestOverlayPermission()
        }
    }

    fun disableOverlay() {
        pendingEnable = false
        viewModel.setOverlayEnabled(false)
        OverlayController.stop(context)
    }

    // Re-check the overlay permission when returning from system settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = OverlayController.canDrawOverlays(context)
                hasOverlayPermission = granted
                if (granted && pendingEnable) {
                    pendingEnable = false
                    requestNotificationPermissionIfNeeded()
                    viewModel.setOverlayEnabled(true)
                    OverlayController.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    SquadBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Overlay, account and app info.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LavenderMuted,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // ---------------- Floating overlay ----------------
                SquadCard {
                    SectionTitle("Floating overlay")

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable floating overlay",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Shows squad chat above Free Fire and other apps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LavenderMuted,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = settings.overlayEnabled && hasOverlayPermission,
                            onCheckedChange = { checked ->
                                if (checked) enableOverlay() else disableOverlay()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = PrimaryPurpleDeep,
                                checkedBorderColor = PrimaryPurple,
                                uncheckedThumbColor = LavenderMuted,
                                uncheckedTrackColor = OutlineSoft,
                                uncheckedBorderColor = OutlinePurple,
                            ),
                        )
                    }

                    if (!hasOverlayPermission) {
                        Spacer(Modifier.height(10.dp))
                        PermissionNotice(
                            text = "SquadChat needs the \"Display over other apps\" permission for the floating overlay.",
                            actionLabel = "Allow",
                            onClick = { requestOverlayPermission() },
                        )
                    }

                    if (settings.overlayEnabled && hasOverlayPermission) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "The overlay stays active when you leave this app. Android can still stop it when memory is low; reopen SquadChat to start it again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LavenderMuted,
                        )
                    }

                    SectionDivider()

                    Text(
                        text = "Overlay mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = Lavender,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModeChip(
                            label = "Compact",
                            selected = settings.overlayMode == OverlayMode.COMPACT,
                            onClick = { viewModel.setOverlayMode(OverlayMode.COMPACT) },
                            modifier = Modifier.weight(1f),
                        )
                        ModeChip(
                            label = "Expanded",
                            selected = settings.overlayMode == OverlayMode.EXPANDED,
                            onClick = { viewModel.setOverlayMode(OverlayMode.EXPANDED) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (settings.overlayMode == OverlayMode.COMPACT) {
                            "Compact: latest 3 messages only. No text box and no keyboard."
                        } else {
                            "Expanded: more messages with a text box. The keyboard opens only when you tap the box."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = LavenderMuted,
                    )

                    SectionDivider()

                    SliderSetting(
                        title = "Message display time",
                        valueLabel = "${settings.displayDurationSec}s",
                        description = "Each compact message fades out after this time. New messages get their own timer.",
                        value = settings.displayDurationSec.toFloat(),
                        valueRange = AppSettings.MIN_DURATION_SEC.toFloat()..AppSettings.MAX_DURATION_SEC.toFloat(),
                        steps = AppSettings.MAX_DURATION_SEC - AppSettings.MIN_DURATION_SEC - 1,
                        onValueChange = { viewModel.setDisplayDuration(it.roundToInt()) },
                    )

                    SliderSetting(
                        title = "Overlay opacity",
                        valueLabel = "${(settings.overlayOpacity * 100).roundToInt()}%",
                        description = "Background darkness of the floating panel.",
                        value = settings.overlayOpacity,
                        valueRange = AppSettings.MIN_OPACITY..AppSettings.MAX_OPACITY,
                        steps = 0,
                        onValueChange = { viewModel.setOverlayOpacity((it * 20f).roundToInt() / 20f) },
                    )

                    SectionDivider()

                    Text(
                        text = "Overlay position",
                        style = MaterialTheme.typography.labelLarge,
                        color = Lavender,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (settings.anchor == null) {
                            "Custom position (set by dragging the overlay). Pick a spot to snap it back:"
                        } else {
                            "Drag the overlay anywhere, or pick a spot. Use the edge spots to keep game controls free."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = LavenderMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnchorRow(
                            left = OverlayAnchor.TOP_LEFT,
                            right = OverlayAnchor.TOP_RIGHT,
                            selected = settings.anchor,
                            onSelect = viewModel::setAnchor,
                        )
                        AnchorRow(
                            left = OverlayAnchor.MIDDLE_LEFT,
                            right = OverlayAnchor.MIDDLE_RIGHT,
                            selected = settings.anchor,
                            onSelect = viewModel::setAnchor,
                        )
                        AnchorRow(
                            left = OverlayAnchor.BOTTOM_LEFT,
                            right = OverlayAnchor.BOTTOM_RIGHT,
                            selected = settings.anchor,
                            onSelect = viewModel::setAnchor,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = viewModel::resetPosition) {
                        Text("Reset position", color = Lavender, fontWeight = FontWeight.SemiBold)
                    }
                }

                // ---------------- Account ----------------
                SquadCard {
                    SectionTitle("Account")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(PrimaryPurpleDeep, PrimaryPurpleDark)
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = username.take(1).uppercase().ifEmpty { "?" },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = username.ifEmpty { "—" },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Squad member",
                                style = MaterialTheme.typography.bodySmall,
                                color = LavenderMuted,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Logout", fontWeight = FontWeight.SemiBold)
                    }
                }

                // ---------------- About ----------------
                SquadCard {
                    SectionTitle("About")
                    InfoRow("App version", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    InfoRow(
                        "Data source",
                        if (BackendConfig.isConfigured) "Supabase (live squad chat)" else "Local demo data",
                    )
                    InfoRow(
                        "Backend",
                        if (BackendConfig.isConfigured) {
                            "Supabase configured"
                        } else {
                            "Supabase not configured"
                        },
                    )
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { if (!loggingOut) showLogoutDialog = false },
            containerColor = CardDark,
            titleContentColor = TextPrimary,
            textContentColor = LavenderMuted,
            title = { Text("Log out?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = "The floating overlay will stop. You will need your username and squad PIN to sign in again.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        OverlayController.stop(context)
                        viewModel.logout()
                        showLogoutDialog = false
                    },
                    enabled = !loggingOut,
                ) {
                    Text("Logout", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLogoutDialog = false },
                    enabled = !loggingOut,
                ) {
                    Text("Cancel", color = Lavender)
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = TextPrimary,
        modifier = Modifier.padding(bottom = 12.dp),
    )
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        color = OutlineSoft,
        thickness = 1.dp,
        modifier = Modifier.padding(vertical = 14.dp),
    )
}

@Composable
private fun PermissionNotice(
    text: String,
    actionLabel: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = WarnAmber.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = WarnAmber,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClick) {
                Text(actionLabel, color = Lavender, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) PrimaryPurple.copy(alpha = 0.20f) else CardElevated,
        border = BorderStroke(1.dp, if (selected) PrimaryPurple else OutlinePurple),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) PrimaryPurpleLight else LavenderMuted,
            )
        }
    }
}

@Composable
private fun AnchorRow(
    left: OverlayAnchor,
    right: OverlayAnchor,
    selected: OverlayAnchor?,
    onSelect: (OverlayAnchor) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnchorChip(
            anchor = left,
            selected = selected == left,
            onClick = { onSelect(left) },
            modifier = Modifier.weight(1f),
        )
        AnchorChip(
            anchor = right,
            selected = selected == right,
            onClick = { onSelect(right) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AnchorChip(
    anchor: OverlayAnchor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (selected) PrimaryPurple.copy(alpha = 0.20f) else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) PrimaryPurple else OutlinePurple),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = anchor.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) PrimaryPurpleLight else LavenderMuted,
            )
        }
    }
}

@Composable
private fun SliderSetting(
    title: String,
    valueLabel: String,
    description: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelLarge,
            color = PrimaryPurpleLight,
        )
    }
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        valueRange = valueRange,
        steps = steps,
        colors = SliderDefaults.colors(
            thumbColor = PrimaryPurpleLight,
            activeTrackColor = PrimaryPurple,
            inactiveTrackColor = OutlineSoft,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
        modifier = Modifier.padding(top = 2.dp),
    )
    Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = LavenderMuted,
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = LavenderMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
    }
}
