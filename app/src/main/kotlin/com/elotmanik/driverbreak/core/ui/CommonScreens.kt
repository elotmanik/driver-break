package com.elotmanik.driverbreak.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.elotmanik.driverbreak.R

object CommonTestTags {
    const val LOADING = "loading"
    const val ERROR_MESSAGE = "errorMessage"
    const val SIGN_OUT = "signOut"
    const val BACK = "back"
}

@Composable
fun LoadingScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(CommonTestTags.LOADING),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(text = stringResource(R.string.loading), modifier = Modifier.padding(top = 16.dp))
    }
}

/** A full-screen message with an optional retry, back and sign-out. */
@Composable
fun MessageScreen(
    title: String?,
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title != null) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag(CommonTestTags.ERROR_MESSAGE),
        )
        if (onRetry != null) {
            Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
        if (onBack != null) {
            BackButton(onBack)
        }
        if (onSignOut != null) {
            SignOutButton(onSignOut)
        }
    }
}

@Composable
fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onBack, modifier = modifier.testTag(CommonTestTags.BACK)) {
        Text(stringResource(R.string.back))
    }
}

@Composable
fun SignOutButton(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onSignOut, modifier = modifier.testTag(CommonTestTags.SIGN_OUT)) {
        Text(stringResource(R.string.sign_out))
    }
}

@Composable
fun ErrorText(@StringRes messageRes: Int?, modifier: Modifier = Modifier) {
    if (messageRes == null) return
    Text(
        text = stringResource(messageRes),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.testTag(CommonTestTags.ERROR_MESSAGE),
    )
}
