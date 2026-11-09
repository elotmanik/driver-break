package com.elotmanik.driverbreak.merchant.scan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.BackButton
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.SignOutButton

object MerchantScanTestTags {
    const val SCREEN = "merchantScanScreen"
    const val HINT = "merchantScanHint"
    const val ALLOW_CAMERA = "merchantScanAllowCamera"
    const val OPEN_SETTINGS = "merchantScanOpenSettings"
    const val CAMERA = "merchantScanCamera"
    const val CAMERA_RETRY = "merchantScanCameraRetry"
    const val SUBMITTING = "merchantScanSubmitting"
    const val RECORDED = "merchantScanRecorded"
    const val SCAN_ANOTHER = "merchantScanAnother"
    const val SCAN_RETRY = "merchantScanRetry"
}

@Composable
fun MerchantScanScreen(
    restaurantId: String,
    sessionKey: Int,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MerchantScanViewModel = viewModel(
        key = "merchantScan-$restaurantId",
        factory = MerchantScanViewModel.factory(restaurantId),
    ),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var cameraGranted by rememberSaveable { mutableStateOf(context.hasCameraPermission()) }
    var permissionAsked by rememberSaveable { mutableStateOf(false) }
    var cameraUnavailable by rememberSaveable { mutableStateOf(false) }
    var cameraAttempt by rememberSaveable { mutableIntStateOf(0) }
    fun retryCamera() {
        cameraUnavailable = false
        cameraAttempt++
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionAsked = true
        cameraGranted = granted
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraUnavailableNow = rememberUpdatedState(cameraUnavailable)
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cameraGranted = context.hasCameraPermission()
                // Read at resume time. The effect outlives the composition that created it.
                if (cameraUnavailableNow.value) retryCamera()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(sessionKey) {
        viewModel.onOpen(sessionKey)
    }
    // Debug builds only. Release collects nothing. The emulator has no QR in front of the lens.
    LaunchedEffect(viewModel) {
        ScanCodeInjector.codes.collect { viewModel.onCodeScanned(it) }
    }
    val activity = context.findActivity()
    val showSettings = permissionAsked && !cameraGranted && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
    val scanning = cameraGranted && state == MerchantScanUiState.Scanning
    MerchantScanContent(
        state = state,
        cameraGranted = cameraGranted,
        showSettings = showSettings,
        cameraUnavailable = cameraUnavailable,
        onAllowCamera = { permissionLauncher.launch(Manifest.permission.CAMERA) },
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        },
        onScanAgain = viewModel::onScanAgain,
        onRetryCamera = ::retryCamera,
        onBack = onBack,
        onSignOut = onSignOut,
        modifier = modifier,
        camera = {
            if (scanning) {
                QrCameraPreview(
                    onCode = viewModel::onPreviewCode,
                    onUnavailable = { cameraUnavailable = true },
                    bindAttempt = cameraAttempt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .testTag(MerchantScanTestTags.CAMERA),
                )
                DisposableEffect(viewModel) {
                    viewModel.setCameraActive(true)
                    onDispose { viewModel.setCameraActive(false) }
                }
            }
        },
    )
}

@Composable
fun MerchantScanContent(
    state: MerchantScanUiState,
    cameraGranted: Boolean,
    showSettings: Boolean,
    cameraUnavailable: Boolean,
    onAllowCamera: () -> Unit,
    onOpenSettings: () -> Unit,
    onScanAgain: () -> Unit,
    onRetryCamera: () -> Unit = {},
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    camera: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag(MerchantScanTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.merchant_scan_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        when {
            state is MerchantScanUiState.Failed -> {
                ErrorText(messageRes = state.errorRes)
                Button(
                    onClick = onScanAgain,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(MerchantScanTestTags.SCAN_RETRY),
                ) {
                    Text(stringResource(R.string.retry))
                }
            }
            state == MerchantScanUiState.Recorded -> {
                Text(
                    text = stringResource(R.string.merchant_scan_recorded),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(MerchantScanTestTags.RECORDED),
                )
                Button(
                    onClick = onScanAgain,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(MerchantScanTestTags.SCAN_ANOTHER),
                ) {
                    Text(stringResource(R.string.merchant_scan_another))
                }
            }
            state == MerchantScanUiState.Submitting -> {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.merchant_scan_submitting),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(MerchantScanTestTags.SUBMITTING),
                )
            }
            !cameraGranted -> CameraPermission(showSettings, onAllowCamera, onOpenSettings)
            else -> {
                Text(
                    text = stringResource(R.string.merchant_scan_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(MerchantScanTestTags.HINT),
                )
                camera()
                if (cameraUnavailable) {
                    Text(
                        text = stringResource(R.string.merchant_scan_camera_unavailable),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onRetryCamera,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(MerchantScanTestTags.CAMERA_RETRY),
                    ) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }
        BackButton(onBack = onBack)
        SignOutButton(onSignOut = onSignOut)
    }
}

@Composable
private fun CameraPermission(
    showSettings: Boolean,
    onAllowCamera: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Text(
        text = stringResource(R.string.merchant_scan_permission),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    if (showSettings) {
        Button(
            onClick = onOpenSettings,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(MerchantScanTestTags.OPEN_SETTINGS),
        ) {
            Text(stringResource(R.string.merchant_scan_open_settings))
        }
    } else {
        Button(
            onClick = onAllowCamera,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(MerchantScanTestTags.ALLOW_CAMERA),
        ) {
            Text(stringResource(R.string.merchant_scan_allow_camera))
        }
    }
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
