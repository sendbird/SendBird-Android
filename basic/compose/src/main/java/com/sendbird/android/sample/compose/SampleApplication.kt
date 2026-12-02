package com.sendbird.android.sample.compose

import android.app.Application
import com.sendbird.android.sample.compose.data.AppPreferences
import com.sendbird.android.sample.compose.data.ChatSession
import com.sendbird.android.sample.compose.data.clearCachedUploads
import com.sendbird.android.sample.compose.push.Notifications
import com.sendbird.android.sample.compose.push.PushRegistrar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class SampleApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.session.initialize()
        Notifications.createChannel(this)
        container.appScope.launch { clearCachedUploads() }

        // A push can start the process while the app is not running. The SDK drops the payload
        // when no handler is registered yet, so the handler is registered before onCreate()
        // returns, which is why the settings are read blocking. It is only registered for a
        // logged-in user who has push notifications turned on.
        val settings = runBlocking { container.preferences.current() }
        if (settings.isLoggedIn && settings.pushEnabled) container.pushRegistrar.register()
    }
}

/** Manual dependency container. */
class AppContainer(application: Application) {
    /** Outlives every screen. Used for work that must finish after a screen closes. */
    val appScope: CoroutineScope = MainScope()
    val preferences = AppPreferences(application)
    val pushRegistrar = PushRegistrar(preferences)
    val session = ChatSession(application, preferences, pushRegistrar, appScope)
}
