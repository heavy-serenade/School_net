package io.schoolnet.diagnostics

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

class SplitDnsActivity : Activity() {
    private val dark = Color.rgb(12, 16, 32)
    private val panel = Color.rgb(24, 31, 52)
    private val pale = Color.rgb(170, 182, 208)
    private val accent = Color.rgb(94, 210, 182)
    private val pool = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("schoolnet_dns_tunnel", MODE_PRIVATE) }
    private lateinit var endpointField: EditText
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var toggle: Button
    private lateinit var check: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark
        window.navigationBarColor = dark
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) refresh()
    }

    private fun wifi(): Network? {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.allNetworks.firstOrNull {
            val cap = cm.getNetworkCapabilities(it)
            cap != null && cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private fun render() {
        val scroll = ScrollView(this).apply { setBackgroundColor(dark); isFillViewport = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(30))
        }
        scroll.addView(root)
        root.addView(button("← 이전 화면", false) { finish() })
        root.addView(gap(16))
        root.addView(text("SCHOOLNET  /  DNS SPLIT", 12f, accent, true))
        root.addView(gap(8))
        root.addView(text("브롤스타즈 DNS만\n분리 연결", 26f, Color.WHITE, true))
        root.addView(gap(9))
        root.addView(text(
            "모바일 데이터가 아닙니다. 게임의 DNS 요청만 선택한 암호화 DNS 서버로 전달하고 일반 게임 트래픽은 Wi-Fi로 직접 연결합니다.",
            14f, pale
        ))
        root.addView(gap(16))

        val state = card()
        state.addView(text("현재 상태", 14f, pale, true))
        state.addView(gap(7))
        status = text("확인 중", 16f, Color.WHITE, true)
        state.addView(status)
        root.addView(state)
        root.addView(gap(13))

        val config = card()
        config.addView(text("DNS over HTTPS 서버", 17f, Color.WHITE, true))
        config.addView(gap(7))
        config.addView(text(
            "Google·Cloudflare DoH는 학교에서 실패했으므로 다른 서버를 테스트해야 합니다. 직접 관리하는 서버 주소도 입력할 수 있습니다.",
            13f, pale
        ))
        config.addView(gap(10))
        endpointField = EditText(this).apply {
            setSingleLine(true)
            setText(prefs.getString("endpoint", SplitDnsVpnService.DEFAULT_ENDPOINT))
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(dp(12), 0, dp(12), 0)
            background = shape(Color.rgb(38, 48, 72), 12)
            layoutParams = LinearLayout.LayoutParams(-1, dp(48))
        }
        config.addView(endpointField)
        config.addView(gap(8))
        config.addView(button("AdGuard 비필터링 DNS", false) {
            endpointField.setText("https://unfiltered.adguard-dns.com/dns-query")
        })
        config.addView(gap(7))
        config.addView(button("Quad9 DNS", false) {
            endpointField.setText("https://dns.quad9.net/dns-query")
        })
        root.addView(config)
        root.addView(gap(12))

        check = button("Wi-Fi에서 서버 연결 검사", false) { checkEndpoint() }
        root.addView(check)
        root.addView(gap(10))
        result = text("DNS 서버가 연결되는지 먼저 확인하세요.", 13f, pale)
        root.addView(result)
        root.addView(gap(14))
        toggle = button("DNS 분리 시작", true) { changeTunnel() }
        root.addView(toggle)
        root.addView(gap(10))
        root.addView(button("브롤스타즈 실행", false) {
            try {
                val intent = packageManager.getLaunchIntentForPackage("com.supercell.brawlstars")
                if (intent != null) startActivity(intent)
                else Toast.makeText(this, "브롤스타즈 앱을 찾지 못했습니다.", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Toast.makeText(this, "게임을 직접 실행해 주세요.", Toast.LENGTH_LONG).show()
            }
        })
        root.addView(gap(17))
        val notes = card()
        notes.addView(text("실험 기능의 한계", 16f, Color.rgb(250, 193, 92), true))
        notes.addView(gap(8))
        notes.addView(text(
            "• Android VPN 권한이 필요하지만 게임 전체 패킷은 중계하지 않습니다.\n" +
                "• DNS 서버에 접속하지 못하면 해결되지 않습니다.\n" +
                "• 게임 서버 IP/포트까지 차단돼 있으면 로그인되지 않을 수 있습니다.\n" +
                "• 다른 VPN 및 PCAPdroid와 동시 작동이 제한될 수 있습니다.\n" +
                "• 실제 학교 Wi-Fi에서의 동작은 아직 검증되지 않았습니다.",
            13f, pale
        ))
        root.addView(notes)
        setContentView(scroll)
        refresh()
    }

    private fun validEndpoint(): URL? = try {
        val url = URL(endpointField.text.toString().trim())
        if (url.protocol == "https" && url.host.isNotBlank() &&
            url.userInfo == null && url.port in listOf(-1, 443)) url else null
    } catch (_: Exception) { null }

    private fun buildQuery(): ByteArray {
        val result = ArrayList<Byte>()
        byteArrayOf(0x42, 0x17, 0x01, 0x00, 0x00, 0x01,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00).forEach { result.add(it) }
        for (label in "game.brawlstarsgame.com".split(".")) {
            result.add(label.length.toByte())
            label.toByteArray(Charsets.US_ASCII).forEach { result.add(it) }
        }
        byteArrayOf(0x00, 0x00, 0x01, 0x00, 0x01).forEach { result.add(it) }
        return result.toByteArray()
    }

    private fun checkEndpoint() {
        val url = validEndpoint()
        val network = wifi()
        if (url == null || network == null) {
            result.text = "HTTPS URL 및 현재 Wi-Fi 연결을 확인해 주세요."
            return
        }
        check.isEnabled = false
        result.text = "Wi-Fi에서 DoH 요청 중…"
        pool.execute {
            var conn: HttpsURLConnection? = null
            val begin = System.nanoTime()
            val message = try {
                val query = buildQuery()
                conn = network.openConnection(URL(url.toString())) as HttpsURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.setRequestProperty("Content-Type", "application/dns-message")
                conn.setRequestProperty("Accept", "application/dns-message")
                conn.outputStream.use { it.write(query) }
                if (conn.responseCode != 200) throw IOException("HTTP " + conn.responseCode)
                val answer = conn.inputStream.use { it.readBytes() }
                if (answer.size < 12 || answer[0] != query[0] || answer[1] != query[1] ||
                    (answer[2].toInt() and 0x80) == 0) throw IOException("Invalid DNS response")
                val code = answer[3].toInt() and 0x0f
                val elapsedMs = (System.nanoTime() - begin) / 1_000_000
                if (code == 0) "✓ DNS 서버 응답 성공 (" + elapsedMs + "ms)"
                else "△ DNS 서버 응답: DNS 오류 코드 " + code
            } catch (e: Exception) {
                "✕ DNS 서버 연결 실패: " + e.javaClass.simpleName +
                    (e.message?.take(80)?.let { " (" + it + ")" } ?: "")
            } finally {
                conn?.disconnect()
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    result.text = message
                    check.isEnabled = true
                }
            }
        }
    }

    private fun changeTunnel() {
        status.text = "시작 버튼 입력 확인 · 연결 상태 검사 중"
        if (SplitDnsVpnService.running) {
            try {
                startService(Intent(this, SplitDnsVpnService::class.java)
                    .setAction(SplitDnsVpnService.ACTION_STOP))
                status.text = "DNS 분리 중지 요청 전송"
            } catch (e: Exception) {
                status.text = "중지 실패: " + e.javaClass.simpleName + ": " + e.message
            }
            status.postDelayed({ refresh() }, 800)
            return
        }
        val currentWifi = wifi()
        val endpoint = validEndpoint()
        if (currentWifi == null) {
            status.text = "시작 중단: Android에서 Wi-Fi 네트워크를 찾지 못했습니다."
            Toast.makeText(this, "Wi-Fi 연결 확인 필요", Toast.LENGTH_LONG).show()
            return
        }
        if (endpoint == null) {
            status.text = "시작 중단: DNS 서버 HTTPS 주소가 올바르지 않습니다."
            Toast.makeText(this, "DNS 주소 확인 필요", Toast.LENGTH_LONG).show()
            return
        }
        try {
            status.text = "VPN 권한 상태 확인 중…"
            val permission = VpnService.prepare(this)
            if (permission != null) {
                status.text = "Android VPN 승인 창을 요청했습니다."
                @Suppress("DEPRECATION")
                startActivityForResult(permission, 640)
            } else {
                status.text = "이미 VPN 권한이 승인되어 있습니다. 서비스 시작 중…"
                startTunnel()
            }
        } catch (e: Exception) {
            status.text = "VPN 권한 요청 실패: " + e.javaClass.simpleName + ": " + e.message
        }
    }

    @Deprecated("Android VPN permission result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 640) {
            if (resultCode == RESULT_OK) {
                status.text = "VPN 권한 승인 완료. 서비스 시작 중…"
                startTunnel()
            } else {
                status.text = "Android VPN 권한이 거부되거나 취소됐습니다."
            }
        }
    }

    private fun startTunnel() {
        val endpoint = validEndpoint()?.toString()
        if (endpoint == null) {
            status.text = "시작 실패: DNS 주소가 유효하지 않습니다."
            return
        }
        prefs.edit().putString("endpoint", endpoint).apply()
        val intent = Intent(this, SplitDnsVpnService::class.java)
            .setAction(SplitDnsVpnService.ACTION_START)
            .putExtra(SplitDnsVpnService.EXTRA_ENDPOINT, endpoint)
        try {
            startForegroundService(intent)
            status.text = "VPN 서비스 시작 명령 전송 완료. 잠시 후 상태 확인…"
            status.postDelayed({ if (!isFinishing && !isDestroyed) refresh() }, 1200)
        } catch (e: Exception) {
            status.text = "VPN 서비스 실행 실패: " + e.javaClass.simpleName + ": " + e.message
        }
    }

    private fun refresh() {
        val running = SplitDnsVpnService.running
        val latest = prefs.getString("status", "아직 실행하지 않았습니다.")
        val count = prefs.getInt("queries", 0)
        val failures = prefs.getInt("failures", 0)
        val error = prefs.getString("last_error", "")
        status.text = (if (running) "DNS 전용 VPN 동작 중" else "DNS 전용 VPN 꺼짐") +
            "\n" + latest + "\nDNS 요청: " + count + "건 / 실패: " + failures +
            (if (error.isNullOrBlank()) "" else "\n최근 오류: " + error)
        toggle.text = if (running) "DNS 분리 중지" else "DNS 분리 시작"
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = shape(panel, 17)
    }

    private fun button(name: String, primary: Boolean, action: () -> Unit): Button =
        Button(this).apply {
            text = name
            isAllCaps = false
            textSize = 14f
            setTextColor(if (primary) dark else Color.WHITE)
            background = shape(if (primary) accent else panel, 12)
            layoutParams = LinearLayout.LayoutParams(-1, dp(if (primary) 52 else 45))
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
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }
}
