package com.elotmanik.driverbreak.driver.bubble

import kotlinx.coroutines.flow.MutableStateFlow

/** Process-wide bubble state. The service renders it; the ViewModel writes it. */
class BubbleSession {
    val model = MutableStateFlow(BubbleModel.inactive())

    @Volatile
    var answerListener: OfferAnswerListener? = null
}
