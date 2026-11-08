package com.elotmanik.driverbreak.driver.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

object NavigationAppTestTags {
    const val PICKER = "navigationAppPicker"
    const val NONE_INSTALLED = "navigationAppNoneInstalled"
    const val CHOOSE_HINT = "navigationAppChooseHint"

    fun option(packageName: String) = "navigationApp:$packageName"
}

/** Lets the driver pick the app the route opens in. Listed again each time the screen resumes. */
@Composable
fun NavigationAppPicker(
    modifier: Modifier = Modifier,
    viewModel: NavigationAppViewModel = viewModel(factory = NavigationAppViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    NavigationAppContent(state = state, onChoose = viewModel::onChoose, modifier = modifier)
}

@Composable
fun NavigationAppContent(
    state: NavigationAppUiState,
    onChoose: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Listing apps is quick. Nothing is shown meanwhile rather than a flashing spinner.
    val ready = state as? NavigationAppUiState.Ready ?: return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .testTag(NavigationAppTestTags.PICKER),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.navigation_app_title),
            style = MaterialTheme.typography.titleMedium,
        )
        when {
            ready.apps.isEmpty() -> Text(
                text = stringResource(R.string.navigation_app_none_installed),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(NavigationAppTestTags.NONE_INSTALLED),
            )
            ready.selectedPackage == null -> Text(
                text = stringResource(R.string.navigation_app_choose_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(NavigationAppTestTags.CHOOSE_HINT),
            )
        }
        ready.apps.forEach { app ->
            val selected = app.packageName == ready.selectedPackage
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onChoose(app.packageName) })
                    .testTag(NavigationAppTestTags.option(app.packageName)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected, onClick = null)
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Start,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NavigationAppContentPreview() {
    DriverBreakTheme {
        NavigationAppContent(
            state = NavigationAppUiState.Ready(
                apps = listOf(
                    NavigationApp(NavigationRoutes.GOOGLE_MAPS_PACKAGE, "Maps"),
                    NavigationApp(NavigationRoutes.WAZE_PACKAGE, "Waze"),
                ),
                selectedPackage = NavigationRoutes.WAZE_PACKAGE,
            ),
            onChoose = {},
        )
    }
}
