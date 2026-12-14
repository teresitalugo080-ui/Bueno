package com.ejemplo.controlbt

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject

/** Muestra la web del control y la une con el Bluetooth. */
@SuppressLint("MissingPermission")
class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var pad: HidGamepad

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        pad = HidGamepad(this) { text ->
            runOnUiThread { web.evaluateJavascript("setStatus(${JSONObject.quote(text)})", null) }
        }
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(Bridge(), "Android")   // en JavaScript: window.Android
        web.loadUrl("file:///android_asset/index.html")    // la web va dentro de la app
        setContentView(web)
    }

    /** Funciones que la web puede llamar. */
    inner class Bridge {
        @JavascriptInterface
        fun ready() = runOnUiThread { askPermissions() }

        @JavascriptInterface
        fun send(buttons: Int, hat: Int, lx: Int, ly: Int, rx: Int, ry: Int) =
            pad.send(buttons, hat, lx, ly, rx, ry)

        @JavascriptInterface
        fun visible() = runOnUiThread {
            if (hasPermissions()) {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180))
            } else askPermissions()
        }

        @JavascriptInterface
        fun connect() = runOnUiThread {
            if (!hasPermissions()) { askPermissions(); return@runOnUiThread }
            val devices = pad.pairedDevices()
            AlertDialog.Builder(this@MainActivity)
                .setTitle(if (devices.isEmpty()) "Primero empareja el otro celular" else "Conectar con")
                .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, i ->
                    pad.connect(devices[i])
                }
                .show()
        }
    }

    private fun permissions() =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else emptyArray()

    private fun hasPermissions() =
        permissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun askPermissions() {
        if (hasPermissions()) pad.start() else requestPermissions(permissions(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        if (hasPermissions()) pad.start()
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    }

    override fun onDestroy() {
        pad.stop()
        super.onDestroy()
    }
}
