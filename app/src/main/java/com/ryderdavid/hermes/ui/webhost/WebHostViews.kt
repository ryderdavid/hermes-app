package com.ryderdavid.hermes.ui.webhost

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import java.util.concurrent.Executor

/**
 * Shows [view] (a WebView owned elsewhere: the pool, a T2 or T3 holder) in
 * Compose. The view is moved out of any earlier parent first, and only
 * detached, never destroyed, when this leaves composition.
 */
@Composable
fun HostedView(view: View, modifier: Modifier = Modifier) {
    key(view) {
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    (view.parent as? ViewGroup)?.removeView(view)
                    addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
            },
            modifier = modifier,
            onRelease = { it.removeAllViews() },
        )
    }
}

/** A T1 page from the [T1HostPool], held while this is in composition and parked after. */
@Composable
fun rememberPooledHost(page: HostPage): TrustedHost {
    val context = LocalContext.current
    val pool = remember { T1HostPool.get(context) }
    val host = remember(page) { pool.acquire(page) }
    DisposableEffect(host) { onDispose { pool.release(host) } }
    return host
}

/**
 * Starts the WebView provider in the background (placement rule W2,
 * Flutter `WebViewStartUp`), once, when the first card whose workspace is a
 * WebView is shown; never at launch. No WebView is created here.
 */
object WebViewWarmUp {
    @Volatile private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val background = Executor { task -> Thread(task, "webview-startup").start() }
        val config = WebViewStartUpConfig.Builder(background).setShouldRunUiThreadStartUpTasks(false).build()
        val main = Handler(Looper.getMainLooper())
        runCatching {
            WebViewCompat.startUpWebView(
                context.applicationContext,
                config,
                object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                    override fun onResult(value: WebViewStartUpResult) {
                        main.post { Log.i(TAG, "started; ui thread ${value.totalTimeInUiThreadMillis} ms") }
                    }
                    override fun onError(error: WebViewStartupException) {
                        Log.w(TAG, "start-up failed: ${error.message}")
                    }
                },
            )
        }.onFailure { Log.w(TAG, "start-up failed: ${it.message}") }
    }

    private const val TAG = "HermesWebViewStartUp"
}

/** Warms the WebView provider while this is shown. */
@Composable
fun WebViewWarmUpEffect() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { WebViewWarmUp.start(context) }
}
