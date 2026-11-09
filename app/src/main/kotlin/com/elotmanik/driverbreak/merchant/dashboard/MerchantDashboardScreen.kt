package com.elotmanik.driverbreak.merchant.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.LoadingScreen
import com.elotmanik.driverbreak.core.ui.MessageScreen
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.merchant.MerchantHomeTestTags

object MerchantDashboardTestTags {
    const val EMPTY = "merchantDashboardEmpty"
    const val OFFER_TEXT = "merchantOfferText"
    const val SAVE_OFFER = "merchantSaveOffer"
    const val VISIT_COUNT = "merchantVisitCount"
    const val RETRY_VISITS = "merchantRetryVisits"

    fun offerSwitch(restaurantId: String) = "merchantOfferSwitch_$restaurantId"

    fun offerText(restaurantId: String) = "${OFFER_TEXT}_$restaurantId"

    fun saveOffer(restaurantId: String) = "${SAVE_OFFER}_$restaurantId"

    fun visitCount(restaurantId: String) = "${VISIT_COUNT}_$restaurantId"

    fun retryVisits(restaurantId: String) = "${RETRY_VISITS}_$restaurantId"

    fun pending(restaurantId: String) = "merchantPending_$restaurantId"

    fun scan(restaurantId: String) = "merchantScanButton_$restaurantId"
}

@Composable
fun MerchantDashboardScreen(
    onScanRestaurant: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MerchantDashboardViewModel = viewModel(factory = MerchantDashboardViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    // Coming back from the scan screen composes the dashboard again without a
    // new resume, so the visit count is refreshed here as well as on resume.
    LaunchedEffect(viewModel) { viewModel.onScreenVisible() }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onScreenVisible()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    MerchantDashboardContent(
        state = state,
        onOfferActiveChange = viewModel::onOfferActiveChange,
        onOfferTextChange = viewModel::onOfferTextChange,
        onSaveOfferText = viewModel::onSaveOfferText,
        onRetry = viewModel::onRetry,
        onRetryVisitCount = viewModel::onRetryVisitCount,
        onScanRestaurant = onScanRestaurant,
        onSignOut = onSignOut,
        modifier = modifier,
    )
}

@Composable
fun MerchantDashboardContent(
    state: MerchantDashboardUiState,
    onOfferActiveChange: (String, Boolean) -> Unit,
    onOfferTextChange: (String, String) -> Unit,
    onSaveOfferText: (String) -> Unit,
    onRetry: () -> Unit,
    onRetryVisitCount: (String) -> Unit,
    onScanRestaurant: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .testTag(MerchantHomeTestTags.SCREEN),
    ) {
        when (state) {
            MerchantDashboardUiState.Loading -> LoadingScreen()
            MerchantDashboardUiState.NoRestaurant -> NoRestaurant(onSignOut)
            is MerchantDashboardUiState.Failed -> MessageScreen(
                title = stringResource(R.string.merchant_home_title),
                message = stringResource(state.errorRes),
                onRetry = onRetry,
                onSignOut = onSignOut,
            )
            is MerchantDashboardUiState.Ready -> ReadyDashboard(
                state = state,
                onOfferActiveChange = onOfferActiveChange,
                onOfferTextChange = onOfferTextChange,
                onSaveOfferText = onSaveOfferText,
                onRetryVisitCount = onRetryVisitCount,
                onScanRestaurant = onScanRestaurant,
                onSignOut = onSignOut,
            )
        }
    }
}

@Composable
private fun NoRestaurant(onSignOut: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.merchant_home_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.merchant_dashboard_empty),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag(MerchantDashboardTestTags.EMPTY),
        )
        SignOutButton(onSignOut = onSignOut)
    }
}

@Composable
private fun ReadyDashboard(
    state: MerchantDashboardUiState.Ready,
    onOfferActiveChange: (String, Boolean) -> Unit,
    onOfferTextChange: (String, String) -> Unit,
    onSaveOfferText: (String) -> Unit,
    onRetryVisitCount: (String) -> Unit,
    onScanRestaurant: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.merchant_home_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        state.restaurants.forEach { card ->
            key(card.id) {
                RestaurantOffer(
                    card = card,
                    onOfferActiveChange = onOfferActiveChange,
                    onOfferTextChange = onOfferTextChange,
                    onSaveOfferText = onSaveOfferText,
                    onRetryVisitCount = onRetryVisitCount,
                    onScanRestaurant = onScanRestaurant,
                )
            }
        }
        ErrorText(messageRes = state.errorRes)
        SignOutButton(onSignOut = onSignOut, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun RestaurantOffer(
    card: MerchantRestaurantCard,
    onOfferActiveChange: (String, Boolean) -> Unit,
    onOfferTextChange: (String, String) -> Unit,
    onSaveOfferText: (String) -> Unit,
    onRetryVisitCount: (String) -> Unit,
    onScanRestaurant: (String) -> Unit,
) {
    Text(text = card.name, style = MaterialTheme.typography.titleLarge)
    if (!card.validated) {
        Text(
            text = stringResource(R.string.merchant_restaurant_pending),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(MerchantDashboardTestTags.pending(card.id)),
        )
    }
    Button(
        onClick = { onScanRestaurant(card.id) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MerchantDashboardTestTags.scan(card.id)),
    ) {
        Text(stringResource(R.string.merchant_scan_button))
    }
    val statusRes = if (card.offerActive) R.string.merchant_offer_active else R.string.merchant_offer_inactive
    val switchDescription = stringResource(R.string.merchant_offer_switch)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = stringResource(statusRes), modifier = Modifier.weight(1f))
        Switch(
            checked = card.offerActive,
            onCheckedChange = { onOfferActiveChange(card.id, it) },
            enabled = !card.isSaving,
            modifier = Modifier
                .semantics { contentDescription = switchDescription }
                .testTag(MerchantDashboardTestTags.offerSwitch(card.id)),
        )
    }
    OutlinedTextField(
        value = card.draftOfferText,
        onValueChange = { onOfferTextChange(card.id, it) },
        label = { Text(stringResource(R.string.merchant_offer_line_label)) },
        supportingText = { Text(stringResource(R.string.merchant_offer_hint)) },
        singleLine = true,
        enabled = !card.isSaving,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MerchantDashboardTestTags.offerText(card.id)),
    )
    Button(
        onClick = { onSaveOfferText(card.id) },
        enabled = card.offerTextChanged && !card.isSaving,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MerchantDashboardTestTags.saveOffer(card.id)),
    ) {
        Text(stringResource(R.string.merchant_offer_save))
    }
    VisitCount(card = card, onRetryVisitCount = onRetryVisitCount)
}

@Composable
private fun VisitCount(card: MerchantRestaurantCard, onRetryVisitCount: (String) -> Unit) {
    when (val count = card.visitCount) {
        VisitCountUi.Loading -> Text(text = stringResource(R.string.merchant_visits_loading))
        is VisitCountUi.Ready -> {
            val shown = count.count.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            Text(
                text = pluralStringResource(R.plurals.merchant_visit_count, shown, shown),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag(MerchantDashboardTestTags.visitCount(card.id)),
            )
        }
        is VisitCountUi.Failed -> {
            Text(text = stringResource(count.errorRes), color = MaterialTheme.colorScheme.error)
            OutlinedButton(
                onClick = { onRetryVisitCount(card.id) },
                modifier = Modifier.testTag(MerchantDashboardTestTags.retryVisits(card.id)),
            ) {
                Text(stringResource(R.string.merchant_visits_retry))
            }
        }
    }
}
