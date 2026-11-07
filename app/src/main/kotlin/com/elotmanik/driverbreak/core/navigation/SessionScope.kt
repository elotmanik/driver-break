package com.elotmanik.driverbreak.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Holds the ViewModel store of the current session. It lives at Activity scope,
 * so it survives configuration changes, and swaps in a fresh store whenever the
 * session key changes: a different signed-in user or signing out.
 */
class SessionViewModelStores : ViewModel() {
    private var sessionKey: String? = null
    private var store = ViewModelStore()

    fun storeFor(key: String): ViewModelStore {
        if (key != sessionKey) {
            store.clear()
            store = ViewModelStore()
            sessionKey = key
        }
        return store
    }

    override fun onCleared() {
        store.clear()
    }
}

/**
 * Gives [content] a ViewModel store tied to [sessionKey]. ViewModels created
 * inside never outlive the session: after a sign-out or a change of user, screens
 * start from fresh ViewModels instead of the previous user's state.
 */
@Composable
fun SessionScope(sessionKey: String, content: @Composable () -> Unit) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current) { "SessionScope needs a ViewModelStoreOwner" }
    val stores: SessionViewModelStores = viewModel(viewModelStoreOwner = parent)
    val store = stores.storeFor(sessionKey)
    val owner = remember(store, parent) { SessionStoreOwner(store, parent) }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        content()
    }
}

/** Keeps the parent's default factory and creation extras, which hold the Application. */
private class SessionStoreOwner(
    override val viewModelStore: ViewModelStore,
    private val parent: ViewModelStoreOwner,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = (parent as? HasDefaultViewModelProviderFactory)?.defaultViewModelProviderFactory
            ?: ViewModelProvider.NewInstanceFactory()

    override val defaultViewModelCreationExtras: CreationExtras
        get() = (parent as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras
            ?: CreationExtras.Empty
}
