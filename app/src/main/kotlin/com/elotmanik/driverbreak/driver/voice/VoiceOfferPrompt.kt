package com.elotmanik.driverbreak.driver.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

object VoiceOfferTestTags {
    const val PROMPT = "voiceOfferPrompt"
    const val NAME = "voiceOfferName"
    const val ACCEPT = "voiceOfferAccept"
    const val DECLINE = "voiceOfferDecline"
    const val LISTENING = "voiceOfferListening"
}

/**
 * Announces [offer] by voice and shows the ✓ and ✗ buttons until the driver
 * answers or the offer expires. Calls exactly one of [onAccepted], [onDeclined]
 * or [onDismissed], once.
 *
 * Only the restaurant name is shown: the driver hears the rest, and details wait
 * until the car is stopped. The floating bubble (#7) hosts the same buttons over
 * navigation apps.
 */
@Composable
fun VoiceOfferPrompt(
    offer: VoiceOffer,
    onAccepted: (VoiceOffer) -> Unit,
    onDeclined: (VoiceOffer) -> Unit,
    onDismissed: (VoiceOffer) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VoiceOfferViewModel = viewModel(factory = VoiceOfferViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val announcement = LocalResources.current.offerAnnouncement(offer)
    LaunchedEffect(offer, announcement) { viewModel.present(offer, announcement) }
    // Leaving the screen silences the offer, except for a configuration change,
    // which keeps it going without repeating it.
    val activity = LocalActivity.current
    DisposableEffect(offer, viewModel) {
        onDispose {
            if (activity?.isChangingConfigurations != true) viewModel.withdraw(offer)
        }
    }

    val accepted by rememberUpdatedState(onAccepted)
    val declined by rememberUpdatedState(onDeclined)
    val dismissed by rememberUpdatedState(onDismissed)
    LaunchedEffect(state) {
        // Hidden once delivered, so a recreated screen does not act twice.
        when (val current = state) {
            is VoiceOfferUiState.Answered -> {
                viewModel.onResultDelivered()
                when (current.answer) {
                    OfferAnswer.ACCEPT -> accepted(current.offer)
                    OfferAnswer.DECLINE -> declined(current.offer)
                }
            }
            is VoiceOfferUiState.Expired -> {
                viewModel.onResultDelivered()
                dismissed(current.offer)
            }
            VoiceOfferUiState.Hidden, is VoiceOfferUiState.Showing -> Unit
        }
    }

    VoiceOfferContent(
        state = state,
        onAccept = viewModel::onAccept,
        onDecline = viewModel::onDecline,
        modifier = modifier,
    )
}

@Composable
fun VoiceOfferContent(
    state: VoiceOfferUiState,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showing = state as? VoiceOfferUiState.Showing ?: return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag(VoiceOfferTestTags.PROMPT),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = showing.offer.name,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag(VoiceOfferTestTags.NAME),
        )
        // Same order as on the bubble (#7): ✓ above, ✗ below. They differ in shape and color.
        AnswerButton(
            symbol = stringResource(R.string.voice_offer_accept_symbol),
            description = stringResource(R.string.voice_offer_accept),
            color = ACCEPT_COLOR,
            shape = CircleShape,
            tag = VoiceOfferTestTags.ACCEPT,
            onClick = onAccept,
        )
        AnswerButton(
            symbol = stringResource(R.string.voice_offer_decline_symbol),
            description = stringResource(R.string.voice_offer_decline),
            color = DECLINE_COLOR,
            shape = RoundedCornerShape(12.dp),
            tag = VoiceOfferTestTags.DECLINE,
            onClick = onDecline,
        )
        if (showing.listening) {
            Text(
                text = stringResource(R.string.voice_offer_listening),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(VoiceOfferTestTags.LISTENING),
            )
        }
    }
}

@Composable
private fun AnswerButton(
    symbol: String,
    description: String,
    color: Color,
    shape: Shape,
    tag: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = Modifier
            .size(ANSWER_BUTTON_SIZE)
            .testTag(tag)
            .semantics { contentDescription = description },
    ) {
        Text(text = symbol, fontSize = 32.sp)
    }
}

/** Well above the 48dp minimum touch area. */
private val ANSWER_BUTTON_SIZE = 72.dp
private val ACCEPT_COLOR = Color(0xFF1B7F3B)
private val DECLINE_COLOR = Color(0xFFB3261E)

@Preview(showBackground = true)
@Composable
private fun VoiceOfferContentPreview() {
    DriverBreakTheme {
        VoiceOfferContent(
            state = VoiceOfferUiState.Showing(
                VoiceOffer("r1", "Chez Marco", 200, "stationnement souvent disponible", "sandwich et boisson à 7 euros"),
                listening = true,
            ),
            onAccept = {},
            onDecline = {},
        )
    }
}
