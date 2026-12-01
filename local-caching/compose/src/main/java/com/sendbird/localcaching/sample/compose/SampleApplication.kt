package com.sendbird.localcaching.sample.compose

import android.app.Application
import com.sendbird.localcaching.sample.compose.data.AppPreferences
import com.sendbird.localcaching.sample.compose.data.ChatSession
import com.sendbird.localcaching.sample.compose.push.Notifications
import com.sendbird.localcaching.sample.compose.push.PushRegistrar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope

class SampleApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.session.initialize()
        Notifications.createChannel(this)

        // A push can start the process while the app is not running. The SDK drops the payload
        // when no handler is registered yet, so the handler is registered before onCreate()
        // returns. SamplePushHandler ignores pushes while logged out, and the token is registered
        // only once a user connects.
        container.pushRegistrar.register()
    }
}

/** Manual dependency container. */
class AppContainer(application: Application) {
    /** Outlives every screen. Used for work that must finish after a screen closes. */
    val appScope: CoroutineScope = MainScope()
    val preferences = AppPreferences(application)
    val pushRegistrar = PushRegistrar()
    val session = ChatSession(application, preferences, pushRegistrar, appScope)
}
