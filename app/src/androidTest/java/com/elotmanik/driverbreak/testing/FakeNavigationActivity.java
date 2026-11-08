package com.elotmanik.driverbreak.testing;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/**
 * Shows the route it was asked for, so a UI Automator test can read it.
 *
 * Java on purpose: it runs in the test APK's own process, where the app's
 * Kotlin runtime is not on the class path, as in a separate navigation app.
 */
public class FakeNavigationActivity extends Activity {

    /** The text view's content description, for UI Automator. */
    public static final String ROUTE_DESCRIPTION = "fakeNavigationRoute";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView route = new TextView(this);
        String uri = getIntent().getDataString();
        route.setText(uri == null ? "" : uri);
        route.setContentDescription(ROUTE_DESCRIPTION);
        route.setPadding(48, 48, 48, 48);
        setContentView(route);
    }
}
