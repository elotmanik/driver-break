package com.elotmanik.driverbreak.driver.bubble

/** Shows or hides the bubble. The window itself lives in [BubbleOverlayService]. */
interface BubbleOverlay {
    fun update(model: BubbleModel)

    fun setAnswerListener(listener: OfferAnswerListener?)

    companion object {
        val NONE: BubbleOverlay = object : BubbleOverlay {
            override fun update(model: BubbleModel) = Unit

            override fun setAnswerListener(listener: OfferAnswerListener?) = Unit
        }
    }
}
