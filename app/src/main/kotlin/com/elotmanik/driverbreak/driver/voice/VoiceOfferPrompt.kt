package com.elotmanik.driverbreak.driver.voice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.theme.ActionTokens
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object VoiceOfferTestTags {
    const val PROMPT = "voiceOfferPrompt"
    const val ACCEPT = "voiceOfferAccept"
    const val DECLINE = "voiceOfferDecline"
    const val ACCEPT_MARK = "voiceOfferAcceptMark"
    const val DECLINE_MARK = "voiceOfferDeclineMark"
    const val LISTENING = "voiceOfferListening"
}

/**
 * Announces [offer] by voice and shows the ✓ and ✗ buttons until the driver
 * answers or the offer expires. Calls exactly one of [onAccepted], [onDeclined]
 * or [onDismissed], once.
 *
 * The restaurant is not shown here: the driver hears it, and the driver home
 * names it above the prompt (#76). The floating bubble (#7) hosts the same buttons over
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
    val offers = remember(viewModel) { MutableStateFlow<VoiceOffer?>(offer) }
    SideEffect { offers.value = offer }
    VoiceOfferHost(
        offers = offers,
        onAccepted = onAccepted,
        onDeclined = onDeclined,
        onDismissed = onDismissed,
        viewModel = viewModel,
    )
    VoiceOfferPanel(viewModel = viewModel, modifier = modifier)
}

/**
 * Announces each offer [offers] holds and calls exactly one of [onAccepted],
 * [onDeclined] or [onDismissed], once per offer. Null withdraws the offer
 * announced, without an answer.
 *
 * It draws nothing and does not wait for the screen to redraw: the offer and the
 * answer are collected as they come, so the announcement and the handling of the answer
 * go on while the app is in the background with only the bubble showing (#78).
 * The search service's microphone type is meant to keep a spoken "oui" or "non"
 * available then (#89). That spoken answer, on a real phone, is pending and not done.
 * The bubble's ✓ and ✗ answer either way.
 * Leaving the composition withdraws the offer, except for a configuration change,
 * which keeps it going without repeating it.
 */
@Composable
fun VoiceOfferHost(
    offers: StateFlow<VoiceOffer?>,
    onAccepted: (VoiceOffer) -> Unit,
    onDeclined: (VoiceOffer) -> Unit,
    onDismissed: (VoiceOffer) -> Unit,
    viewModel: VoiceOfferViewModel = viewModel(factory = VoiceOfferViewModel.Factory),
) {
    val resources = LocalResources.current
    LaunchedEffect(offers, viewModel, resources) {
        var presented: VoiceOffer? = null
        offers.collect { offer ->
            if (offer != null) {
                viewModel.present(offer, resources.offerAnnouncement(offer))
            } else {
                presented?.let(viewModel::withdraw)
            }
            presented = offer
        }
    }
    val activity = LocalActivity.current
    DisposableEffect(offers, viewModel) {
        onDispose {
            if (activity?.isChangingConfigurations != true) offers.value?.let(viewModel::withdraw)
        }
    }

    val accepted by rememberUpdatedState(onAccepted)
    val declined by rememberUpdatedState(onDeclined)
    val dismissed by rememberUpdatedState(onDismissed)
    LaunchedEffect(viewModel) {
        // Hidden once delivered, so a recreated screen does not act twice.
        viewModel.uiState.collect { state ->
            when (state) {
                is VoiceOfferUiState.Answered -> {
                    viewModel.onResultDelivered()
                    when (state.answer) {
                        OfferAnswer.ACCEPT -> accepted(state.offer)
                        OfferAnswer.DECLINE -> declined(state.offer)
                    }
                }
                is VoiceOfferUiState.Expired -> {
                    viewModel.onResultDelivered()
                    dismissed(state.offer)
                }
                VoiceOfferUiState.Hidden, is VoiceOfferUiState.Showing -> Unit
            }
        }
    }
}

/**
 * How to answer what [VoiceOfferHost] is announcing: the ✓ and ✗ buttons, unless
 * [showButtons] is false because the bubble already shows them (#78), and the
 * voice hint while listening. The restaurant's name is left to the driver home's
 * title, so it is on screen once (#76).
 */
@Composable
fun VoiceOfferPanel(
    modifier: Modifier = Modifier,
    showButtons: Boolean = true,
    viewModel: VoiceOfferViewModel = viewModel(factory = VoiceOfferViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    VoiceOfferContent(
        state = state,
        onAccept = viewModel::onAccept,
        onDecline = viewModel::onDecline,
        modifier = modifier,
        showButtons = showButtons,
    )
}

@Composable
fun VoiceOfferContent(
    state: VoiceOfferUiState,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
    showButtons: Boolean = true,
) {
    val showing = state as? VoiceOfferUiState.Showing ?: return
    // Nothing to draw, so no empty gap on the screen.
    if (!showButtons && !showing.listening) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag(VoiceOfferTestTags.PROMPT),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Same order as on the bubble (#7): ✓ above, ✗ below. They differ in shape and color.
        // Left to the bubble while it shows them, so only one pair is ever on screen (#78).
        if (showButtons) {
            AnswerButton(
                symbol = stringResource(R.string.voice_offer_accept_symbol),
                description = stringResource(R.string.voice_offer_accept),
                colors = AnswerColors(ActionTokens.Accept, ActionTokens.OnAccept),
                border = BorderStroke(ActionTokens.AcceptRingWidth, ActionTokens.AcceptRing),
                shape = CircleShape,
                tag = VoiceOfferTestTags.ACCEPT,
                markTag = VoiceOfferTestTags.ACCEPT_MARK,
                onClick = onAccept,
            )
            AnswerButton(
                symbol = stringResource(R.string.voice_offer_decline_symbol),
                description = stringResource(R.string.voice_offer_decline),
                colors = AnswerColors(ActionTokens.Decline, ActionTokens.OnDecline),
                border = BorderStroke(ActionTokens.DeclineBorderWidth, ActionTokens.DeclineBorder),
                shape = RoundedCornerShape(12.dp),
                tag = VoiceOfferTestTags.DECLINE,
                markTag = VoiceOfferTestTags.DECLINE_MARK,
                onClick = onDecline,
            )
        }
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
    colors: AnswerColors,
    border: BorderStroke,
    shape: Shape,
    tag: String,
    markTag: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = shape,
        // The default padding leaves 24dp for the mark, less than its size once fonts are enlarged.
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = colors.container, contentColor = colors.content),
        border = border,
        // A minimum, not a fixed size: the mark is in sp and the button grows with the font scale.
        modifier = Modifier
            .squareOfAtLeast(ANSWER_BUTTON_SIZE)
            .testTag(tag)
            .semantics { contentDescription = description },
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.testTag(markTag),
        )
    }
}

/**
 * A square of at least [min], large enough for its content, so a circle stays a circle when the
 * mark grows with the font scale.
 */
private fun Modifier.squareOfAtLeast(min: Dp): Modifier = layout { measurable, constraints ->
    val side = maxOf(
        min.roundToPx(),
        measurable.maxIntrinsicWidth(Constraints.Infinity),
        measurable.maxIntrinsicHeight(Constraints.Infinity),
    ).coerceAtMost(constraints.maxWidth)
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(side, side) { placeable.place(0, 0) }
}

/** Fixed action colors (#82): never taken from the color scheme. */
private data class AnswerColors(val container: Color, val content: Color)

/** Well above the 48dp minimum touch area. */
private val ANSWER_BUTTON_SIZE = 72.dp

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
