package io.schoolnet.diagnostics

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * User-controlled, carrier-data launch flow for a game.
 * Does not modify the school network, override DNS, create a VPN,
 * or intercept another app's traffic.
 */
class BrawlStarsMobileActivity : Activity() {
    private val dark = Color.rgb(12, 16, 32)
    private val panel = Color.rgb(24, 31, 52)
    private val white = Color.WHITE
    private val secondary = Color.rgb(172, 183, 206)
    private val mint = Color.rgb(94, 210, 182)
    private val yellow = Color.rgb(246, 192, 91)
    private val gamePackage = "com.supercell.brawlstars"

    private lateinit var state: TextView
    private lateinit var detail: TextView
    private lateinit var launchButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark
        window.navigationBarColor = dark
        render()
        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::state.isInitialized) updateStatus()
    }

    private fun render() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(dark)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(30))
        }
        scroll.addView(root)
        root.addView(button("← SchoolNet으로 돌아가기", false) { finish() })
        root.addView(gap(18))
        root.addView(text("SCHOOLNET  /  MOBILE MODE", 12f, mint, true))
        root.addView(gap(6))
        root.addView(text("브롤스타즈\n모바일 연결", 28f, white, true))
        root.addView(gap(9))
        root.addView(text(
            "학교 Wi-Fi에서 확인된 DNS 차단 응답(127.0.0.1)을 무단 변경하지 않고, 본인의 모바일 데이터를 사용할 때만 게임을 실행합니다.",
            14f, secondary
        ))
        root.addView(gap(18))

        val statusCard = card()
        statusCard.addView(text("현재 인터넷 경로", 14f, secondary, true))
        statusCard.addView(gap(8))
        state = text("연결 확인 중", 20f, white, true)
        statusCard.addView(state)
        statusCard.addView(gap(8))
        detail = text("", 13f, secondary)
        statusCard.addView(detail)
        root.addView(statusCard)
        root.addView(gap(14))

        val guide = card()
        guide.addView(text("사용 순서", 17f, white, true))
        guide.addView(gap(10))
        guide.addView(text(
            "1. 아래 '인터넷 설정 열기'를 누르세요.\n" +
                "2. 모바일 데이터를 켜고 Wi-Fi를 직접 끄세요.\n" +
                "3. SchoolNet으로 돌아와 '연결 확인'을 누르세요.\n" +
                "4. 모바일 데이터 연결을 확인한 뒤 게임을 실행하세요.",
            14f, secondary
        ))
        root.addView(guide)
        root.addView(gap(14))

        root.addView(button("인터넷 설정 열기", false) { openInternetControls() })
        root.addView(gap(10))
        root.addView(button("연결 다시 확인", false) { updateStatus() })
        root.addView(gap(10))
        launchButton = button("브롤스타즈 실행", true) { launchBrawlStars() }
        root.addView(launchButton)
        root.addView(gap(16))

        val note = card()
        note.addView(text("사용 전 확인", 16f, yellow, true))
        note.addView(gap(7))
        note.addView(text(
            "• 모바일 데이터 사용량과 요금이 발생할 수 있습니다.\n" +
                "• Wi-Fi 차단을 우회하거나 게임에 특정 DNS/IP를 강제하지 않습니다.\n" +
                "• 게임은 Android의 기본 인터넷 연결을 사용합니다.\n" +
                "• Wi-Fi와 모바일 데이터가 동시에 연결되어 있어도 기본 경로가 Wi-Fi면 실행을 막습니다.",
            13f, secondary
        ))
        root.addView(note)
        setContentView(scroll)
    }

    private fun isCellularDefault(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun updateStatus() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val cap = cm.getNetworkCapabilities(cm.activeNetwork)
        val validated = cap?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val ready = isCellularDefault()
        when {
            cap == null -> {
                state.text = "인터넷 연결 없음"
                state.setTextColor(yellow)
                detail.text = "모바일 데이터를 활성화해 주세요."
            }
            cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> {
                state.text = "VPN 연결 감지"
                state.setTextColor(yellow)
                detail.text = "이 모드는 VPN 연결을 사용하지 않습니다. VPN을 종료하고 다시 확인해 주세요."
            }
            ready -> {
                state.text = "모바일 데이터 준비 완료"
                state.setTextColor(mint)
                detail.text = "Android 기본 네트워크가 검증된 모바일 데이터 연결입니다."
            }
            cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                state.text = "현재 Wi-Fi 사용 중"
                state.setTextColor(yellow)
                detail.text = "학교 Wi-Fi가 기본 경로입니다. 인터넷 설정에서 Wi-Fi를 끄고 돌아오세요."
            }
            cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !validated -> {
                state.text = "모바일 데이터 검증 중"
                state.setTextColor(yellow)
                detail.text = "모바일 데이터 인터넷 연결이 아직 검증되지 않았습니다."
            }
            else -> {
                state.text = "모바일 데이터 미확인"
                state.setTextColor(yellow)
                detail.text = "인터넷 설정을 확인해 주세요."
            }
        }
        launchButton.isEnabled = ready
        launchButton.alpha = if (ready) 1.0f else 0.52f
    }

    private fun openInternetControls() {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        } else Settings.ACTION_WIFI_SETTINGS
        try {
            startActivity(Intent(action))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "휴대폰 설정에서 Wi-Fi를 끄고 데이터를 켜 주세요.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun launchBrawlStars() {
        updateStatus()
        if (!isCellularDefault()) {
            Toast.makeText(this, "모바일 데이터를 연결한 후 실행하세요.", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = packageManager.getLaunchIntentForPackage(gamePackage)
        if (intent == null) {
            Toast.makeText(this, "브롤스타즈가 설치되지 않았거나 실행할 수 없습니다.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "게임 실행에 실패했습니다. 직접 앱을 실행해 주세요.", Toast.LENGTH_LONG).show()
        }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = shape(panel, 18)
    }

    private fun button(value: String, primary: Boolean, action: () -> Unit): Button = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 14f
        setTextColor(if (primary) dark else white)
        background = shape(if (primary) mint else panel, 13)
        layoutParams = LinearLayout.LayoutParams(-1, dp(if (primary) 54 else 48))
        setOnClickListener { action() }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(dp(3).toFloat(), 1f)
        }

    private fun gap(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun shape(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
