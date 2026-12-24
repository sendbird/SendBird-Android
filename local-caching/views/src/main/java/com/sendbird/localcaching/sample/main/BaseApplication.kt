package com.sendbird.localcaching.sample.main

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.handler.InitResultHandler
import com.sendbird.android.params.InitParams
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.fcm.MessagePushHandler
import com.sendbird.localcaching.sample.utils.AppPreferences
import com.sendbird.localcaching.sample.utils.registerPushHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BaseApplication : Application() {

    enum class InitState {
        IN_PROGRESS,

        // The SDK is upgrading its local database, which can take a while.
        MIGRATING,
        FINISHED,
    }

    override fun onCreate() {
        super.onCreate()
        AppPreferences.init(applicationContext)
        ConnectionManager.init(applicationContext)
        MessagePushHandler.createNotificationChannel(applicationContext)

        SendbirdChat.init(InitParams(APP_ID, applicationContext, useCaching = true), object : InitResultHandler {
            override fun onMigrationStarted() {
                _initState.value = InitState.MIGRATING
            }

            override fun onInitFailed(e: SendbirdException) {
                // When the local database cannot be opened, the SDK deletes it and keeps working
                // without local caching, so the app goes on in that case too.
                Log.e(TAG, "SendbirdChat.init() failed.", e)
                _initState.value = InitState.FINISHED
            }

            override fun onInitSucceed() {
                _initState.value = InitState.FINISHED
            }
        })

        if (ConnectionManager.isLoggedIn) {
            registerPushHandler()
        }
    }

    companion object {
        private const val TAG = "BaseApplication"
        private const val APP_ID = "9DA1B1F4-0BE6-4DA8-82C5-2E81DAB56F23"

        private val _initState = MutableStateFlow(InitState.IN_PROGRESS)

        /**
         * Reports when SendbirdChat.init() has finished. With local caching, it opens the local
         * database in the background, so SplashActivity waits for it before connecting.
         */
        val initState: StateFlow<InitState> = _initState.asStateFlow()

        fun getVersionText(context: Context): String {
            val versionName = try {
                val packageManager = context.packageManager
                val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    packageManager.getPackageInfo(context.packageName, 0)
                }
                packageInfo.versionName.orEmpty()
            } catch (e: PackageManager.NameNotFoundException) {
                ""
            }
            return context.getString(R.string.all_app_version, versionName, SendbirdChat.sdkVersion)
        }
    }
}
