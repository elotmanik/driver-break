package com.elotmanik.driverbreak.driver.bubble

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Shows or hides the bubble. The window itself lives in [BubbleOverlayService]. */
interface BubbleOverlay {
    fun update(model: BubbleModel)

    fun setAnswerListener(listener: OfferAnswerListener?)

    /**
     * Clears [owner] and hides the bubble only when [owner] is still current.
     * A ViewModel that is already replaced must not wipe the new one.
     */
    fun release(owner: OfferAnswerListener)

    /** The overlay permission was revoked while the bubble was showing. */
    val permissionLost: Flow<Unit>

    companion object {
        val NONE: BubbleOverlay = object : BubbleOverlay {
            override fun update(model: BubbleModel) = Unit

            override fun setAnswerListener(listener: OfferAnswerListener?) = Unit

            override fun release(owner: OfferAnswerListener) = Unit

            override val permissionLost: Flow<Unit> = emptyFlow()
        }
    }
}
