package com.elotmanik.driverbreak.merchant

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardScreen
import com.elotmanik.driverbreak.merchant.scan.MerchantScanScreen

object MerchantHomeTestTags {
    const val SCREEN = "merchantHomeScreen"
}

/**
 * Merchant landing screen: today's offer, the visit count, and the QR scan.
 * Creating the restaurant itself is feature #9. Until that exists, a merchant
 * with no restaurant sees an empty dashboard and has nothing to scan against.
 */
@Composable
fun MerchantHomeScreen(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    var scanningRestaurantId by rememberSaveable { mutableStateOf<String?>(null) }
    var scanSession by rememberSaveable { mutableIntStateOf(0) }
    val restaurantId = scanningRestaurantId
    if (restaurantId != null) {
        BackHandler { scanningRestaurantId = null }
        MerchantScanScreen(
            restaurantId = restaurantId,
            sessionKey = scanSession,
            onBack = { scanningRestaurantId = null },
            onSignOut = onSignOut,
            modifier = modifier,
        )
    } else {
        MerchantDashboardScreen(
            onScanRestaurant = { id ->
                scanSession += 1
                scanningRestaurantId = id
            },
            onSignOut = onSignOut,
            modifier = modifier,
        )
    }
}
