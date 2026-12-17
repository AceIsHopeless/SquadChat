package com.squadchat.app.ui.login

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.squadchat.app.core.model.SQUAD_PIN_LENGTH
import com.squadchat.app.core.repository.AuthFailureReason
import com.squadchat.app.ui.components.ErrorBanner
import com.squadchat.app.ui.components.SquadBackground
import com.squadchat.app.ui.components.SquadCard
import com.squadchat.app.ui.components.SquadLogo
import com.squadchat.app.ui.theme.CardElevated
import com.squadchat.app.ui.theme.ErrorRed
import com.squadchat.app.ui.theme.Lavender
import com.squadchat.app.ui.theme.LavenderMuted
import com.squadchat.app.ui.theme.OutlinePurple
import com.squadchat.app.ui.theme.OutlineSoft
import com.squadchat.app.ui.theme.PrimaryPurple
import com.squadchat.app.ui.theme.PrimaryPurpleDeep
import com.squadchat.app.ui.theme.TextPrimary
import com.squadchat.app.ui.util.squadViewModel

@Composable
fun LoginScreen(
    modifier: Modifier = Modifier,
) {
    val viewModel: LoginViewModel = squadViewModel { LoginViewModel(it.authRepository) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pinFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    SquadBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(52.dp))
            SquadLogo(size = 84.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "SquadChat",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Private chat for a squad of four.",
                style = MaterialTheme.typography.bodyMedium,
                color = LavenderMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))

            SquadCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                OutlinedTextField(
                    value = state.username,
                    onValueChange = viewModel::onUsernameChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading,
                    singleLine = true,
                    label = { Text("Username") },
                    placeholder = { Text("e.g. ace") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = if (state.errorField == AuthFailureReason.INVALID_USERNAME || state.errorField == AuthFailureReason.ALREADY_CLAIMED) ErrorRed else Lavender,
                        )
                    },
                    isError = state.errorField == AuthFailureReason.INVALID_USERNAME || state.errorField == AuthFailureReason.ALREADY_CLAIMED,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onNext = { pinFocus.requestFocus() }),
                    colors = squadTextFieldColors(),
                )

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = Lavender,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "4-digit squad PIN",
                        style = MaterialTheme.typography.labelMedium,
                        color = Lavender,
                    )
                }
                Spacer(Modifier.height(8.dp))
                PinInput(
                    value = state.pin,
                    onValueChange = viewModel::onPinChange,
                    enabled = !state.isLoading,
                    focusRequester = pinFocus,
                    isError = state.errorField == AuthFailureReason.INVALID_PIN,
                    onDone = {
                        keyboard?.hide()
                        viewModel.submit()
                    },
                )

                val errorMessage = state.error
                if (errorMessage != null) {
                    Spacer(Modifier.height(14.dp))
                    ErrorBanner(message = errorMessage)
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = {
                        keyboard?.hide()
                        viewModel.submit()
                    },
                    enabled = !state.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryPurpleDeep,
                        contentColor = Color.White,
                        disabledContainerColor = PrimaryPurpleDeep.copy(alpha = 0.55f),
                        disabledContentColor = Color.White.copy(alpha = 0.8f),
                    ),
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(10.dp))
                        Text("Signing in…", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    } else {
                        Text("Login", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "Squad members: ace · looter · dark · sankzi",
                style = MaterialTheme.typography.labelSmall,
                color = LavenderMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun squadTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    disabledTextColor = LavenderMuted,
    cursorColor = PrimaryPurple,
    focusedBorderColor = PrimaryPurple,
    unfocusedBorderColor = OutlinePurple,
    disabledBorderColor = OutlineSoft,
    errorBorderColor = ErrorRed,
    focusedLabelColor = Lavender,
    unfocusedLabelColor = LavenderMuted,
    disabledLabelColor = LavenderMuted,
    errorLabelColor = ErrorRed,
    focusedPlaceholderColor = LavenderMuted.copy(alpha = 0.7f),
    unfocusedPlaceholderColor = LavenderMuted.copy(alpha = 0.7f),
    focusedContainerColor = CardElevated,
    unfocusedContainerColor = CardElevated,
    disabledContainerColor = CardElevated.copy(alpha = 0.7f),
    errorContainerColor = CardElevated,
)

/**
 * Four PIN boxes driven by one hidden text field.
 * Shows dots only; the digits never appear on screen.
 */
@Composable
private fun PinInput(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    focusRequester: FocusRequester,
    isError: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val activeIndex = if (focused) value.length.coerceAtMost(SQUAD_PIN_LENGTH - 1) else -1

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            repeat(SQUAD_PIN_LENGTH) { index ->
                val filled = index < value.length
                val active = index == activeIndex
                val borderColor = when {
                    isError -> ErrorRed.copy(alpha = 0.8f)
                    active -> PrimaryPurple
                    filled -> Lavender.copy(alpha = 0.55f)
                    else -> OutlinePurple
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = if (active) PrimaryPurple.copy(alpha = 0.12f) else CardElevated,
                    border = BorderStroke(if (active) 1.5.dp else 1.dp, borderColor),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (filled) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(TextPrimary)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(OutlinePurple.copy(alpha = 0.7f))
                            )
                        }
                    }
                }
            }
        }

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .matchParentSize()
                .focusRequester(focusRequester)
                .onFocusChanged { focused = it.isFocused },
        )
    }
}
