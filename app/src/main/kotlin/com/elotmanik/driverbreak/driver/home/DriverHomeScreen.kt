package com.elotmanik.driverbreak.driver.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.navigation.NavigationAppPicker
import com.elotmanik.driverbreak.driver.navigation.NavigationAppViewModel
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.voice.VoiceOffer
import com.elotmanik.driverbreak.driver.voice.VoiceOfferHost
import com.elotmanik.driverbreak.driver.voice.VoiceOfferPanel
import com.elotmanik.driverbreak.driver.voice.VoiceOfferViewModel

object DriverHomeTestTags {
    const val SCREEN = "driverHomeScreen"
    const val LOOKING_FOR_FOOD = "driverHomeLookingForFood"
    const val OPEN_SETTINGS = "driverHomeOpenSettings"
    const val SHOW_QR = "driverHomeShowQr"
    const val SEARCHING = "driverHomeSearching"
    const val SEARCHING_PARTNER = "driverHomeSearchingPartner"
    const val NO_PARTNER = "driverHomeNoPartner"
    const val PARTNER_FOUND = "driverHomePartnerFound"
    const val STOP_SEARCH = "driverHomeStopSearch"
    const val OVERLAY_PERMISSION = "driverHomeOverlayPermission"
}

/** Android asks for both, and lets the driver pick approximate or precise location. */
private val LOCATION_PERMISSIONS = listOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/**
 * What the dialog asks for. The microphone is asked when the search starts, so
 * no dialog opens later while an offer is announced. Notifications are a runtime
 * permission from API 33 only, and show the search notification while location is in use.
 */
private fun DriverHomeUiState.AskingPermission.permissions(): Array<String> = buildList {
    if (location) addAll(LOCATION_PERMISSIONS)
    if (microphone) add(Manifest.permission.RECORD_AUDIO)
    if (notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

@Composable
fun DriverHomeScreen(
    onShowQr: () -> Unit,
    onSignOut: () -> Unit,
    viewModel: DriverHomeViewModel = viewModel(factory = DriverHomeViewModel.Factory),
    navigationAppViewModel: NavigationAppViewModel = viewModel(factory = NavigationAppViewModel.Factory),
    voiceOfferViewModel: VoiceOfferViewModel = viewModel(factory = VoiceOfferViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        // A partner 200 to 500 meters away cannot be found with an approximate location.
        // Only location gates the search: without the microphone, the driver answers with the buttons,
        // and without notifications, the search runs with its notification hidden.
        viewModel.onPermissionResult(granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true)
    }

    // Marked as shown right away, so recreating the activity does not ask twice.
    val pendingRequest = (state as? DriverHomeUiState.AskingPermission)?.takeIf { !it.requestShown }
    LaunchedEffect(pendingRequest) {
        if (pendingRequest != null) {
            viewModel.onPermissionRequestShown()
            permissionLauncher.launch(pendingRequest.permissions())
        }
    }

    // The search started with the bubble allowed: the driver goes back to Home or
    // the navigation app, and only the bubble shows the offer (#78). Never before
    // the permission dialogs, which come first and are answered on this screen.
    val activity = LocalActivity.current
    val hideApp = (state as? DriverHomeUiState.Searching)?.hideApp == true
    LaunchedEffect(hideApp) {
        // Acknowledged only once done, so a hide that failed stays pending.
        if (hideApp && activity?.moveTaskToBack(true) == true) viewModel.onAppHidden()
    }

    // Collected as it comes, so the announcement and the answer go on with the app hidden.
    VoiceOfferHost(
        offers = viewModel.announcedOffer,
        onAccepted = viewModel::onOfferAccepted,
        onDeclined = viewModel::onOfferDeclined,
        onDismissed = viewModel::onOfferDismissed,
        viewModel = voiceOfferViewModel,
    )

    BackHandler(enabled = state is DriverHomeUiState.Searching, onBack = viewModel::onStopSearch)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshOverlayPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DriverHomeContent(
        state = state,
        onLookingForFood = viewModel::onLookingForFood,
        onStopSearch = viewModel::onStopSearch,
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        },
        onShowQr = onShowQr,
        onSignOut = onSignOut,
        onRequestOverlay = {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        },
        navigationAppPicker = { NavigationAppPicker(viewModel = navigationAppViewModel) },
        offerPrompt = {
            // The bubble shows ✓ and ✗ over this screen too while it is allowed,
            // so the prompt leaves them out: one pair on screen (#78).
            VoiceOfferPanel(
                showButtons = (state as? DriverHomeUiState.Searching)?.overlayGranted != true,
                viewModel = voiceOfferViewModel,
            )
        },
    )
}

/**
 * Leaves both edges to the bubble, which shows over this screen too and which the
 * driver can stick to either edge at any height. So it never covers the text or
 * the stop button (#76).
 */
@Composable
private fun Modifier.clearOfBubble(): Modifier = this
    // Against a cutout, the icon stops there instead of going past the edge (BubbleLayout).
    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    .padding(horizontal = dimensionResource(R.dimen.bubble_icon_size) + 8.dp, vertical = 24.dp)

/**
 * [navigationAppPicker] is shown while the search is off, when the car can be
 * stopped. [offerPrompt] shows the offer announced for the partner found.
 */
@Composable
fun DriverHomeContent(
    state: DriverHomeUiState,
    onLookingForFood: () -> Unit,
    onStopSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowQr: () -> Unit,
    onSignOut: () -> Unit,
    onRequestOverlay: () -> Unit = {},
    modifier: Modifier = Modifier,
    navigationAppPicker: @Composable () -> Unit = {},
    offerPrompt: @Composable (VoiceOffer) -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .then(
                if ((state as? DriverHomeUiState.Searching)?.overlayGranted == true) {
                    Modifier.clearOfBubble()
                } else {
                    Modifier.padding(24.dp)
                },
            )
            .testTag(DriverHomeTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            is DriverHomeUiState.Searching -> SearchingContent(state, onStopSearch, onRequestOverlay, offerPrompt)
            is DriverHomeUiState.Idle -> ActivationContent(
                isEnabled = true,
                errorRes = state.errorRes,
                canOpenSettings = state.canOpenSettings,
                onLookingForFood = onLookingForFood,
                onOpenSettings = onOpenSettings,
                onShowQr = onShowQr,
                onSignOut = onSignOut,
                navigationAppPicker = navigationAppPicker,
            )
            is DriverHomeUiState.AskingPermission -> ActivationContent(
                isEnabled = false,
                errorRes = null,
                canOpenSettings = false,
                onLookingForFood = onLookingForFood,
                onOpenSettings = onOpenSettings,
                onShowQr = onShowQr,
                onSignOut = onSignOut,
                navigationAppPicker = navigationAppPicker,
            )
        }
    }
}

@Composable
private fun ActivationContent(
    isEnabled: Boolean,
    errorRes: Int?,
    canOpenSettings: Boolean,
    onLookingForFood: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowQr: () -> Unit,
    onSignOut: () -> Unit,
    navigationAppPicker: @Composable () -> Unit,
) {
    Button(
        onClick = onLookingForFood,
        enabled = isEnabled,
        modifier = Modifier
            // A minimum, not a fixed height: the label wraps and grows with the system font scale.
            .heightIn(min = 56.dp)
            .testTag(DriverHomeTestTags.LOOKING_FOR_FOOD),
    ) {
        Text(
            text = stringResource(R.string.driver_looking_for_food),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HintText(R.string.driver_location_hint)
        HintText(R.string.driver_microphone_hint)
        HintText(R.string.driver_notification_hint)
    }
    ErrorText(messageRes = errorRes)
    if (canOpenSettings) {
        OutlinedButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag(DriverHomeTestTags.OPEN_SETTINGS),
        ) {
            Text(stringResource(R.string.driver_open_settings))
        }
    }
    navigationAppPicker()
    OutlinedButton(onClick = onShowQr, modifier = Modifier.testTag(DriverHomeTestTags.SHOW_QR)) {
        Text(stringResource(R.string.qr_title))
    }
    SignOutButton(onSignOut = onSignOut)
}

@Composable
private fun HintText(@StringRes textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SearchingContent(
    state: DriverHomeUiState.Searching,
    onStopSearch: () -> Unit,
    onRequestOverlay: () -> Unit,
    offerPrompt: @Composable (VoiceOffer) -> Unit,
) {
    when (val phase = state.phase) {
        SearchPhase.FindingPosition -> {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.driver_finding_position),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(DriverHomeTestTags.SEARCHING),
            )
        }
        SearchPhase.Querying -> {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.driver_searching_partner),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(DriverHomeTestTags.SEARCHING_PARTNER),
            )
        }
        SearchPhase.NoPartnerInRange -> {
            Text(
                text = stringResource(R.string.driver_no_partner),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(DriverHomeTestTags.NO_PARTNER),
            )
        }
        is SearchPhase.PartnerFound -> {
            PartnerFoundContent(phase.partner)
            phase.offer?.let { offerPrompt(it) }
        }
    }
    if (!state.overlayGranted) {
        Text(
            text = stringResource(R.string.bubble_overlay_hint),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(
            onClick = onRequestOverlay,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(DriverHomeTestTags.OVERLAY_PERMISSION),
        ) {
            Text(
                text = stringResource(R.string.bubble_allow_overlay),
                textAlign = TextAlign.Center,
            )
        }
    }
    Button(
        onClick = onStopSearch,
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .testTag(DriverHomeTestTags.STOP_SEARCH),
    ) {
        Text(
            text = stringResource(R.string.driver_stop_search),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PartnerFoundContent(partner: PartnerMatch) {
    Text(
        text = stringResource(R.string.driver_partner_name_distance, partner.name, partner.distanceMeters),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(DriverHomeTestTags.PARTNER_FOUND),
    )
    if (partner.offerText.isNotBlank()) {
        Text(
            text = stringResource(R.string.driver_partner_offer, partner.offerText),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
    if (partner.parkingInfo.isNotBlank()) {
        Text(
            text = stringResource(R.string.driver_partner_parking, partner.parkingInfo),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DriverHomeContentPreview() {
    DriverBreakTheme {
        DriverHomeContent(
            state = DriverHomeUiState.Idle(),
            onLookingForFood = {},
            onStopSearch = {},
            onOpenSettings = {},
            onShowQr = {},
            onSignOut = {},
        )
    }
}
