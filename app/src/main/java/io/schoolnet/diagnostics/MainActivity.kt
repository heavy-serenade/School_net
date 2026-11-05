package io.schoolnet.diagnostics

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Single-action UI for the existing split-DNS connection.
 * The routing and DNS logic stays in SplitDnsVpnService.
 */
class MainActivity : Activity() {
    private val backgroundColor = Color.rgb(12, 16, 32)
    private val foregroundColor = Color.rgb(242, 246, 250)
    private val secondaryColor = Color.rgb(159, 177, 200)
    private val accentColor = Color.rgb(91, 211, 183)
    private val inactiveColor = Color.rgb(99, 112, 137)

    private lateinit var statusDot: TextView
    private lateinit var statusText: TextView
    private lateinit var actionButton: Button
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        buildScreen()
        updateUi()
    }

    override fun onResume() {
        super.onResume()
        if (::actionButton.isInitialized) updateUi()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(36), dp(28), dp(36))
            setBackgroundColor(backgroundColor)
        }

        val brand = TextView(this).apply {
            text = "SchoolNet"
            textSize = 34f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(foregroundColor)
            letterSpacing = -0.025f
        }
        root.addView(brand, LinearLayout.LayoutParams(-1, -2))

        val statusPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(25), dp(16), dp(25))
        }
        statusDot = TextView(this).apply {
            text = "●"
            textSize = 38f
            gravity = Gravity.CENTER
        }
        statusPanel.addView(statusDot, LinearLayout.LayoutParams(-1, -2))
        statusText = TextView(this).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(secondaryColor)
            setTypeface(typeface, Typeface.NORMAL)
        }
        statusPanel.addView(statusText, LinearLayout.LayoutParams(-1, -2))
        root.addView(statusPanel, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(22)
            bottomMargin = dp(18)
        })

        actionButton = Button(this).apply {
            isAllCaps = false
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(backgroundColor)
            minHeight = dp(64)
            background = GradientDrawable().apply {
                setColor(accentColor)
                cornerRadius = dp(20).toFloat()
            }
            setOnClickListener { toggleConnection() }
        }
        root.addView(actionButton, LinearLayout.LayoutParams(-1, dp(64)))

        setContentView(root)
    }

    private fun isWifiAvailable(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return manager.allNetworks.any { network ->
            val caps = manager.getNetworkCapabilities(network)
            caps != null &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private fun toggleConnection() {
        if (busy) return
        if (SplitDnsVpnService.running) {
            busy = true
            showPending("연결 해제 중")
            try {
                startService(
                    Intent(this, SplitDnsVpnService::class.java)
                        .setAction(SplitDnsVpnService.ACTION_STOP)
                )
                actionButton.postDelayed({ if (!isFinishing) finishPending() }, 600)
            } catch (_: Exception) {
                showError()
            }
            return
        }

        if (!isWifiAvailable()) {
            statusText.text = "Wi-Fi 연결이 필요합니다"
            statusDot.setTextColor(inactiveColor)
            return
        }

        try {
            val approval = VpnService.prepare(this)
            if (approval == null) {
                startConnection()
            } else {
                busy = true
                showPending("승인 대기 중")
                @Suppress("DEPRECATION")
                startActivityForResult(approval, 700)
            }
        } catch (_: Exception) {
            showError()
        }
    }

    @Deprecated("VPN permission request callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 700) return
        if (resultCode == RESULT_OK) startConnection()
        else {
            busy = false
            updateUi()
        }
    }

    private fun startConnection() {
        busy = true
        showPending("연결 중")
        val intent = Intent(this, SplitDnsVpnService::class.java)
            .setAction(SplitDnsVpnService.ACTION_START)
            .putExtra(SplitDnsVpnService.EXTRA_ENDPOINT, SplitDnsVpnService.DEFAULT_ENDPOINT)
        try {
            startForegroundService(intent)
            // The VPN service performs TUN establishment on its own lifecycle.
            actionButton.postDelayed({ if (!isFinishing) finishPending() }, 1100)
        } catch (_: Exception) {
            showError()
        }
    }

    private fun finishPending() {
        busy = false
        updateUi()
    }

    private fun showPending(message: String) {
        statusText.text = message
        statusDot.setTextColor(inactiveColor)
        actionButton.isEnabled = false
        actionButton.alpha = 0.55f
    }

    private fun showError() {
        busy = false
        updateUi()
        statusText.text = "연결할 수 없습니다"
    }

    private fun updateUi() {
        if (busy || !::actionButton.isInitialized) return
        val connected = SplitDnsVpnService.running
        statusText.text = if (connected) "연결됨" else "연결 안 됨"
        statusDot.setTextColor(if (connected) accentColor else inactiveColor)
        actionButton.text = if (connected) "끊기" else "연결"
        actionButton.isEnabled = true
        actionButton.alpha = 1f
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
