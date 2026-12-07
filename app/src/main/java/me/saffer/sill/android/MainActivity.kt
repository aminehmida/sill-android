package me.saffer.sill.android

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import me.saffer.sill.android.client.SillClient
import me.saffer.sill.android.crypto.PairLink
import me.saffer.sill.android.ui.ConnectScreen
import me.saffer.sill.android.ui.SillTheme
import me.saffer.sill.android.ui.StreamScreen

class MainActivity : ComponentActivity() {
    private lateinit var client: SillClient
    private var fullScreen by mutableStateOf(false)
    private var streaming = false
    private lateinit var fullScreenControls: me.saffer.sill.android.ui.FullScreenControls

    private fun changeFullScreen(on: Boolean) {
        fullScreen = on
        fullScreenControls.enabled = on
        immersive(streaming)
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (::fullScreenControls.isInitialized) fullScreenControls.dispatch(event) { super.dispatchTouchEvent(it) }
        else super.dispatchTouchEvent(event)

    /** A sill://pair link another app handed over: always confirmed first (iOS does the same). */
    private var pendingLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        client = SillClient.get(this)
        fullScreenControls = me.saffer.sill.android.ui.FullScreenControls(this,
            shakeEnabled = { client.shakeShowsControls }, showControls = { changeFullScreen(false) })
        changeFullScreen(savedInstanceState?.getBoolean("fullScreen") == true)
        if (client.clipboard == null) client.clipboard = me.saffer.sill.android.clipboard.ClipboardSync(applicationContext)
        if (client.sound == null) client.sound = me.saffer.sill.android.audio.MacSound(applicationContext).also { it.onHeadphonesOut = client::headphonesOut }
        handle(intent)
        setContent {
            SillTheme {
                androidx.compose.material3.Surface(color = androidx.compose.ui.graphics.Color.Black, contentColor = androidx.compose.ui.graphics.Color.White) {
                    SillApp(client, pendingLink, onLinkAnswered = { pendingLink = null }, onStreaming = { streaming = it; if (!it) changeFullScreen(false); immersive(it) }, onHoldAwake = ::holdAwake,
                        fullScreen = fullScreen, onFullScreen = ::changeFullScreen)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        client.onForeground()
        fullScreenControls.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive(streaming)
        (client.clipboard as? me.saffer.sill.android.clipboard.ClipboardSync)?.onFocusChanged(hasFocus)
    }

    override fun onStop() {
        fullScreenControls.stop()
        super.onStop()
        if (!isChangingConfigurations) client.onStopped()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("fullScreen", fullScreen)
        super.onSaveInstanceState(outState)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        intent.data?.takeIf { it.scheme == "sill" }?.let { pendingLink = it.toString() }
        if (!BuildConfig.DEBUG) return
        // DEBUG only: drive pairing and connecting from adb (the iOS harness's -SillPairURL and -SillConnect).
        if (intent.getBooleanExtra("forget", false)) client.savedMacs.forEach { client.forget(it) }
        intent.getStringExtra("pairUrl")?.let { Log.i("Sill", "debug: pairing by link"); client.pairWithLink(it, intent.getStringExtra("pairAddress")) }
        val code = intent.getStringExtra("pairCode")
        val address = intent.getStringExtra("pairAddress")
        if (code != null && address != null && intent.getStringExtra("pairUrl") == null) client.pairWithCode(address, code)
        if (intent.getBooleanExtra("connect", false)) client.savedMacs.firstOrNull()?.let { client.connect(it) }
        if (intent.hasExtra("hud")) client.setHud(intent.getBooleanExtra("hud", false))
        intent.getStringExtra("serviceType")?.let { type ->
            client.debugDiscovery(type, intent.getStringExtra("homeOverride")?.let { me.saffer.sill.android.net.Endpoint.parse(it, 0) })
        }
        intent.getStringExtra("tapHome")?.let { name -> client.homeMacs.firstOrNull { it.serviceName.startsWith(name) }?.let(client::tapHome) }
        intent.getStringExtra("homeCode")?.let { client.pairHomeCode(it) }
    }

    /** While streaming: no system bars (a swipe brings them back for a moment). */
    private fun immersive(on: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * The screen stays on while a stream is used (DeviceIdlePolicy): until 10 minutes after the last
     * use, then the device's own screen timeout applies, and the session ends as it always did.
     */
    private fun holdAwake(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
fun SillApp(client: SillClient, pendingLink: String?, onLinkAnswered: () -> Unit, onStreaming: (Boolean) -> Unit, onHoldAwake: (Boolean) -> Unit, fullScreen: Boolean = false, onFullScreen: (Boolean) -> Unit = {}) {
    val phase = client.phase
    val streaming = phase is SillClient.Phase.Streaming || (phase is SillClient.Phase.Connecting && phase.reconnecting)
    LaunchedEffect(streaming) { onStreaming(streaming) }
    val holdAwake = client.holdAwake
    LaunchedEffect(holdAwake) { onHoldAwake(holdAwake) }
    if (streaming) StreamScreen(client, fullScreen, onFullScreen) else ConnectScreen(client)

    if (pendingLink != null) {
        val name = (PairLink.parse(pendingLink) as? PairLink.Companion.Result.Ok)?.link?.name
        AlertDialog(
            onDismissRequest = onLinkAnswered,
            title = { Text(if (name != null) "Pair with $name?" else "Not a Sill pairing link") },
            text = { Text(if (name != null) "A link asks this device to pair with $name. Pair only if you opened it from your own Mac." else "The link couldn’t be read.") },
            confirmButton = {
                if (name != null) TextButton(onClick = { onLinkAnswered(); client.pairWithLink(pendingLink) }) { Text("Pair") }
            },
            dismissButton = { TextButton(onClick = onLinkAnswered) { Text("Cancel") } },
        )
    }
}
