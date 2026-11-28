package com.elotmanik.driverbreak.driver.location

/**
 * Keeps an activated search running while another app, such as Waze or Google
 * Maps, is in front. The app only holds "while in use" location, so Android
 * delivers fixes with no Driver Break screen visible only while a foreground
 * service of type `location` runs. When the microphone is allowed, that service
 * is also type `microphone`, so the microphone can stay available for a spoken
 * answer (#89). That spoken answer, on a real phone, is pending and not done.
 * See [SearchLocationService].
 */
interface SearchForeground {
    /**
     * Starts the foreground service for [owner]'s search. Returns false when
     * Android refused to start it, for example because the app is not in front:
     * the search then only runs while the driver home is on screen.
     */
    fun start(owner: Any): Boolean

    /**
     * Ends the service, which removes its notification. Does nothing when a
     * newer [owner] has taken it over, so a cleared ViewModel cannot end the
     * next session's search.
     */
    fun stop(owner: Any)

    companion object {
        /** No service: the search only runs while the driver home is on screen. */
        val NONE: SearchForeground = object : SearchForeground {
            override fun start(owner: Any): Boolean = false

            override fun stop(owner: Any) = Unit
        }
    }
}
