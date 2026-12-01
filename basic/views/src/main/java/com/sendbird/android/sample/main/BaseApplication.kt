package com.sendbird.android.sample.main

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.handler.InitResultHandler
import com.sendbird.android.params.InitParams
import com.sendbird.android.sample.R
import com.sendbird.android.sample.fcm.MessagePushHandler
import com.sendbird.android.sample.utils.AppPreferences
import com.sendbird.android.sample.utils.UploadCopies
import com.sendbird.android.sample.utils.registerPushHandler

class BaseApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppPreferences.init(applicationContext)
        ConnectionManager.init(applicationContext)
        MessagePushHandler.createNotificationChannel(applicationContext)

        // This app does not use local caching.
        SendbirdChat.init(InitParams(APP_ID, applicationContext, useCaching = false), object : InitResultHandler {
            override fun onMigrationStarted() {
                // Only called when local caching is enabled.
            }

            override fun onInitFailed(e: SendbirdException) {
                Log.e(TAG, "SendbirdChat.init() failed.", e)
            }

            override fun onInitSucceed() = Unit
        })

        if (ConnectionManager.isLoggedIn) {
            registerPushHandler()
        }
        UploadCopies.deleteAll(this)
    }

    companion object {
        private const val TAG = "BaseApplication"
        private const val APP_ID = "9DA1B1F4-0BE6-4DA8-82C5-2E81DAB56F23"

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
