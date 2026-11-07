package com.elotmanik.driverbreak.account

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.MessageScreen

object AdminAccountTestTags {
    const val SCREEN = "adminAccountScreen"
}

/** The admin role is assigned manually and has nothing to do in the app yet (#12). */
@Composable
fun AdminAccountScreen(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    MessageScreen(
        title = stringResource(R.string.admin_title),
        message = stringResource(R.string.admin_body),
        onSignOut = onSignOut,
        modifier = modifier.testTag(AdminAccountTestTags.SCREEN),
    )
}
