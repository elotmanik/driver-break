package com.elotmanik.driverbreak

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.elotmanik.driverbreak.core.navigation.AppRoot
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DriverBreakTheme {
                AppRoot()
            }
        }
    }
}
