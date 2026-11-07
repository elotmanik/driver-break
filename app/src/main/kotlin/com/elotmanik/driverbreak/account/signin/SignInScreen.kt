package com.elotmanik.driverbreak.account.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

object SignInTestTags {
    const val SCREEN = "signInScreen"
    const val EMAIL = "signInEmail"
    const val PASSWORD = "signInPassword"
    const val SUBMIT = "signInSubmit"
    const val TOGGLE_MODE = "signInToggleMode"
    const val GOOGLE = "signInGoogle"
}

@Composable
fun SignInScreen(viewModel: SignInViewModel = viewModel(factory = SignInViewModel.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SignInContent(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::onSubmit,
        onToggleMode = viewModel::onToggleMode,
        onGoogleSignIn = { viewModel.onGoogleSignIn(context) },
    )
}

@Composable
fun SignInContent(
    state: SignInUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onToggleMode: () -> Unit,
    onGoogleSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val creating = state.mode == SignInMode.CREATE_ACCOUNT
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag(SignInTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(
            text = stringResource(if (creating) R.string.create_account_title else R.string.sign_in_title),
            style = MaterialTheme.typography.titleMedium,
        )
        OutlinedTextField(
            value = state.email,
            onValueChange = onEmailChange,
            label = { Text(stringResource(R.string.email_label)) },
            singleLine = true,
            enabled = !state.isLoading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SignInTestTags.EMAIL),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = { Text(stringResource(R.string.password_label)) },
            singleLine = true,
            enabled = !state.isLoading,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SignInTestTags.PASSWORD),
        )
        ErrorText(messageRes = state.errorRes)
        Button(
            onClick = onSubmit,
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SignInTestTags.SUBMIT),
        ) {
            Text(stringResource(if (creating) R.string.create_account_button else R.string.sign_in_button))
        }
        if (state.isGoogleAvailable) {
            OutlinedButton(
                onClick = onGoogleSignIn,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(SignInTestTags.GOOGLE),
            ) {
                Text(stringResource(R.string.google_sign_in_button))
            }
        }
        TextButton(
            onClick = onToggleMode,
            enabled = !state.isLoading,
            modifier = Modifier.testTag(SignInTestTags.TOGGLE_MODE),
        ) {
            Text(stringResource(if (creating) R.string.switch_to_sign_in else R.string.switch_to_create_account))
        }
        if (state.isLoading) {
            CircularProgressIndicator()
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SignInContentPreview() {
    DriverBreakTheme {
        SignInContent(
            state = SignInUiState(isGoogleAvailable = true),
            onEmailChange = {},
            onPasswordChange = {},
            onSubmit = {},
            onToggleMode = {},
            onGoogleSignIn = {},
        )
    }
}
