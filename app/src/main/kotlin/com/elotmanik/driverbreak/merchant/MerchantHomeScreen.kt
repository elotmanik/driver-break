package com.elotmanik.driverbreak.merchant

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.MessageScreen

object MerchantHomeTestTags {
    const val SCREEN = "merchantHomeScreen"
}

/** Merchant landing screen. Restaurant sign-up (#9) and the dashboard (#10) replace it. */
@Composable
fun MerchantHomeScreen(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    MessageScreen(
        title = stringResource(R.string.merchant_home_title),
        message = stringResource(R.string.merchant_home_body),
        onSignOut = onSignOut,
        modifier = modifier.testTag(MerchantHomeTestTags.SCREEN),
    )
}
