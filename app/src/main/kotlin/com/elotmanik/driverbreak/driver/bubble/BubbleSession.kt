package com.elotmanik.driverbreak.driver.bubble

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicReference

/** Process-wide bubble state. The service renders it; the ViewModel writes it. */
class BubbleSession {
    val model = MutableStateFlow(BubbleModel.inactive())

    private val listener = AtomicReference<OfferAnswerListener?>(null)

    private val permissionLostEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emitted when the overlay permission is gone while the bubble was up. */
    val permissionLost: SharedFlow<Unit> = permissionLostEvents.asSharedFlow()

    fun answerListener(): OfferAnswerListener? = listener.get()

    fun setAnswerListener(next: OfferAnswerListener?) {
        listener.set(next)
    }

    /**
     * Drops [owner] only when it is still the registered listener.
     * Returns false when a newer owner has already replaced it.
     */
    fun release(owner: OfferAnswerListener): Boolean = listener.compareAndSet(owner, null)

    fun reportPermissionLost() {
        permissionLostEvents.tryEmit(Unit)
    }
}
