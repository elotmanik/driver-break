package com.elotmanik.driverbreak.account.role

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

object RoleSelectionTestTags {
    const val SCREEN = "roleSelectionScreen"
    const val NAME = "roleSelectionName"
    const val SUBMIT = "roleSelectionSubmit"

    fun role(role: UserRole) = "role_${role.firestoreValue}"
}

@Composable
fun RoleSelectionScreen(
    onSignOut: () -> Unit,
    viewModel: RoleSelectionViewModel = viewModel(factory = RoleSelectionViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RoleSelectionContent(
        state = state,
        onNameChange = viewModel::onNameChange,
        onRoleSelected = viewModel::onRoleSelected,
        onSubmit = viewModel::onSubmit,
        onSignOut = onSignOut,
    )
}

@Composable
fun RoleSelectionContent(
    state: RoleSelectionUiState,
    onNameChange: (String) -> Unit,
    onRoleSelected: (UserRole) -> Unit,
    onSubmit: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag(RoleSelectionTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.role_title), style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = state.name,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.name_label)) },
            singleLine = true,
            enabled = !state.isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RoleSelectionTestTags.NAME),
        )
        state.roles.forEach { role ->
            RoleCard(
                role = role,
                selected = role == state.selectedRole,
                enabled = !state.isSaving,
                onClick = { onRoleSelected(role) },
            )
        }
        ErrorText(messageRes = state.errorRes)
        Button(
            onClick = onSubmit,
            enabled = !state.isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RoleSelectionTestTags.SUBMIT),
        ) {
            Text(stringResource(R.string.role_continue))
        }
        if (state.isSaving) {
            CircularProgressIndicator()
        }
        SignOutButton(onSignOut = onSignOut)
    }
}

@Composable
private fun RoleCard(role: UserRole, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = if (selected) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    } else {
        CardDefaults.cardColors()
    }
    Card(
        colors = colors,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .testTag(RoleSelectionTestTags.role(role)),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(role.titleRes()), style = MaterialTheme.typography.titleMedium)
            Text(text = stringResource(role.descriptionRes()), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@StringRes
private fun UserRole.titleRes(): Int = when (this) {
    UserRole.DRIVER -> R.string.role_driver
    UserRole.MERCHANT -> R.string.role_merchant
    UserRole.ADMIN -> R.string.admin_title
}

@StringRes
private fun UserRole.descriptionRes(): Int = when (this) {
    UserRole.DRIVER -> R.string.role_driver_description
    UserRole.MERCHANT -> R.string.role_merchant_description
    UserRole.ADMIN -> R.string.admin_body
}

@Preview(showBackground = true)
@Composable
private fun RoleSelectionContentPreview() {
    DriverBreakTheme {
        RoleSelectionContent(
            state = RoleSelectionUiState(name = "Karim", selectedRole = UserRole.DRIVER),
            onNameChange = {},
            onRoleSelected = {},
            onSubmit = {},
            onSignOut = {},
        )
    }
}
