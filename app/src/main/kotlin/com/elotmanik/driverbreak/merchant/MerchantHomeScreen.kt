package com.elotmanik.driverbreak.merchant

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardScreen

object MerchantHomeTestTags {
    const val SCREEN = "merchantHomeScreen"
}

/**
 * Merchant landing screen: today's offer and the visit count.
 * Creating the restaurant itself is feature #9. Until that exists, a merchant
 * with no restaurant sees an empty dashboard.
 */
@Composable
fun MerchantHomeScreen(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    MerchantDashboardScreen(onSignOut = onSignOut, modifier = modifier)
}
