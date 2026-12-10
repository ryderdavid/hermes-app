package com.ryderdavid.hermes

import android.app.Application

class HermesApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.ryderdavid.hermes.core.network.Http.useAddressStore(com.ryderdavid.hermes.core.network.PrefsAddressStore(this))
        container = AppContainer(this)
        container.reconnectTriggers.install()
        container.push.start()
        // Debug builds only: lets chrome://inspect open the app's WebViews.
        if (BuildConfig.DEBUG) runCatching { android.webkit.WebView.setWebContentsDebuggingEnabled(true) }
    }
}
