package com.elotmanik.driverbreak.account.qr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.BackButton
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.LoadingScreen
import com.elotmanik.driverbreak.core.ui.MessageScreen
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

/**
 * The text encoded in the QR code, so tests can compare the displayed code
 * with the stored token. Custom semantics keys are not read out by
 * accessibility services and never appear on screen.
 */
val QrCodeContent = SemanticsPropertyKey<String>("QrCodeContent")
var SemanticsPropertyReceiver.qrCodeContent by QrCodeContent

object DriverQrTestTags {
    const val SCREEN = "driverQrScreen"
    const val QR_CODE = "driverQrCode"
    const val REGENERATE = "driverQrRegenerate"
}

@Composable
fun DriverQrScreen(
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    viewModel: DriverQrViewModel = viewModel(factory = DriverQrViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DriverQrContent(
        state = state,
        onRegenerate = viewModel::onRegenerate,
        onRetry = viewModel::onRetry,
        onBack = onBack,
        onSignOut = onSignOut,
    )
}

@Composable
fun DriverQrContent(
    state: DriverQrUiState,
    onRegenerate: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        DriverQrUiState.Loading -> LoadingScreen(modifier)
        is DriverQrUiState.Failed -> MessageScreen(
            title = stringResource(R.string.qr_title),
            message = stringResource(state.errorRes),
            onRetry = onRetry,
            onBack = onBack,
            onSignOut = onSignOut,
            modifier = modifier,
        )
        is DriverQrUiState.Ready -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
                .testTag(DriverQrTestTags.SCREEN),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = stringResource(R.string.qr_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(R.string.qr_hint),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            QrCode(content = state.qrToken)
            ErrorText(messageRes = state.errorRes)
            OutlinedButton(
                onClick = onRegenerate,
                enabled = !state.isRegenerating,
                modifier = Modifier.testTag(DriverQrTestTags.REGENERATE),
            ) {
                Text(stringResource(R.string.qr_regenerate))
            }
            if (state.isRegenerating) {
                CircularProgressIndicator()
            }
            Text(
                text = stringResource(R.string.qr_regenerate_hint),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            BackButton(onBack = onBack)
            SignOutButton(onSignOut = onSignOut)
        }
    }
}

/** Always black on white, whatever the theme, so every scanner can read it. */
@Composable
private fun QrCode(content: String) {
    val matrix = remember(content) { QrCodeMatrix.encode(content) }
    val description = stringResource(R.string.qr_content_description)
    Canvas(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(Color.White)
            .semantics {
                contentDescription = description
                qrCodeContent = content
            }
            .testTag(DriverQrTestTags.QR_CODE),
    ) {
        val module = size.width / matrix.size
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix.isDark(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * module, y * module),
                        // Slight overlap avoids hairline gaps between modules.
                        size = Size(module + 0.5f, module + 0.5f),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DriverQrContentPreview() {
    DriverBreakTheme {
        DriverQrContent(
            state = DriverQrUiState.Ready(qrToken = "preview-token-preview-token-preview-token-x"),
            onRegenerate = {},
            onRetry = {},
            onBack = {},
            onSignOut = {},
        )
    }
}
