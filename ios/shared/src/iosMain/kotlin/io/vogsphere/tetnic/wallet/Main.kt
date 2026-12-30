package io.vogsphere.tetnic.wallet

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import io.vogsphere.tetnic.wallet.data.AppState
import io.vogsphere.tetnic.wallet.data.ChatState
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.ui.AppShell
import io.vogsphere.tetnic.wallet.ui.screens.PeopleLinks
import io.vogsphere.tetnic.wallet.ui.theme.TetTheme
import io.vogsphere.tetnic.wallet.wallet.Bootstrap
import kotlin.reflect.KClass

/** The three states of the app live as long as the app. Without reflection on the iPhone, each is named here. */
private object Models : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    private val app = Application()
    override val viewModelStore = ViewModelStore()
    override val defaultViewModelProviderFactory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T = when (modelClass) {
            AppState::class -> AppState(app)
            TetnicsState::class -> TetnicsState(app)
            ChatState::class -> ChatState(app)
            else -> throw IllegalArgumentException("No such state: $modelClass")
        } as T
    }
    val tetnics get() = ViewModelProvider.create(this)[TetnicsState::class]
}

/** Called by the Swift side for the only screen. */
fun mainViewController() = ComposeUIViewController {
    CompositionLocalProvider(LocalViewModelStoreOwner provides Models) { TetTheme { AppShell() } }
}

/** A link that opened the app. As on Android it only opens the question "Connect to …?" or "Join". */
fun handLink(link: String) { if (!io.vogsphere.tetnic.wallet.ui.screens.GiftLinks.take(link) && !PeopleLinks.take(link)) Models.tetnics.hand(Bootstrap.findCode(link) ?: "") }
