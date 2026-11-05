package io.schoolnet.diagnostics

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.ClipboardManager
import android.content.ClipData
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.IDN
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * Individual network test controls.
 * Deliberately does not intercept traffic of other Android apps.
 * DoH provides a comparison lookup only, not a system resolver override.
 */
class MainActivity : Activity() {
    private val bg = Color.rgb(12, 16, 32)
    private val panelBg = Color.rgb(24, 31, 52)
    private val muted = Color.rgb(169, 182, 208)
    private val accent = Color.rgb(94, 210, 182)
    private val white = Color.WHITE
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs: SharedPreferences by lazy {
        getSharedPreferences("schoolnet_settings", Context.MODE_PRIVATE)
    }

    private lateinit var hostField: EditText
    private lateinit var proxyField: EditText
    private lateinit var portField: EditText
    private lateinit var statusText: TextView
    private lateinit var resultsText: TextView
    private lateinit var runButton: Button
    private var latestReport: String = ""

    private data class Options(
        val systemDns: Boolean,
        val doh: Boolean,
        val direct: Boolean,
        val proxy: Boolean,
        val networkInfo: Boolean,
        val redirectTrace: Boolean,
        val tcp443: Boolean,
        val udpStun: Boolean,
        val googleDoh: Boolean,
        val proxyHost: String,
        val proxyPort: Int?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        buildUi()
        refreshNetwork()
    }

    override fun onResume() {
        super.onResume()
        if (::statusText.isInitialized) refreshNetwork()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(30))
        }
        scroll.addView(root)

        root.addView(label("SCHOOLNET  /  LAB", 12f, accent, true))
        root.addView(space(12))
        root.addView(label("연결 방식을\n하나씩 비교해 보자.", 26f, white, true))
        root.addView(space(9))
        root.addView(label("각 기능은 독립적으로 ON/OFF 할 수 있습니다. 선택 상태는 자동 저장됩니다.", 14f, muted))
        root.addView(space(24))

        val networkCard = card()
        networkCard.addView(label("현재 연결", 13f, muted, true))
        networkCard.addView(space(8))
        statusText = label("확인 중", 19f, white, true)
        networkCard.addView(statusText)
        root.addView(networkCard)
        root.addView(space(14))

        val targetCard = card()
        targetCard.addView(label("테스트 대상", 17f, white, true))
        targetCard.addView(space(8))
        targetCard.addView(label("허용된 사이트의 도메인을 입력하세요.", 13f, muted))
        targetCard.addView(space(10))
        hostField = input("github.com", "github.com")
        targetCard.addView(hostField)
        root.addView(targetCard)
        root.addView(space(14))
        val dnsButton = Button(this).apply {
            text = "DNS 차단 정밀 진단 · v0.4"
            isAllCaps = false
            textSize = 15f
            setTextColor(bg)
            background = rounded(accent, 14f)
            layoutParams = LinearLayout.LayoutParams(-1, dp(54))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, DnsAuditActivity::class.java))
            }
        }
        root.addView(dnsButton)
        root.addView(space(14))
        val gameModeButton = Button(this).apply {
            text = "브롤스타즈 Wi-Fi DNS 분리 · v0.6"
            isAllCaps = false
            textSize = 15f
            setTextColor(white)
            background = rounded(panelBg, 14f)
            layoutParams = LinearLayout.LayoutParams(-1, dp(54))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, SplitDnsActivity::class.java))
            }
        }
        root.addView(gameModeButton)
        root.addView(space(14))

        val controlsCard = card()
        controlsCard.addView(label("진단 기능별 스위치", 17f, white, true))
        controlsCard.addView(space(6))
        controlsCard.addView(label("스위치는 이 앱에서 실행할 검사만 선택합니다.", 12f, muted))
        controlsCard.addView(space(12))
        addToggle(controlsCard, "기본 DNS", "현재 네트워크의 DNS 결과와 응답시간", "system_dns", true)
        addToggle(controlsCard, "암호화 DNS (DoH)", "Cloudflare DoH로 A 레코드 비교 조회", "doh", false)
        addToggle(controlsCard, "직접 HTTPS", "현재 연결로 TLS·HTTP 서버 응답 확인", "direct", true)
        addToggle(controlsCard, "프록시 경유 HTTPS", "직접 입력한 HTTP CONNECT 프록시로만 검사", "proxy", false)
        root.addView(controlsCard)
        root.addView(space(14))

        val advancedCard = card()
        advancedCard.addView(label("게임 연결 진단", 17f, white, true))
        advancedCard.addView(space(6))
        advancedCard.addView(label("서로 다른 게임의 공통 네트워크 실패 원인을 좁히는 검사입니다. 게임 자체의 로그인 성공을 보장하지 않습니다.", 12f, muted))
        advancedCard.addView(space(12))
        addToggle(advancedCard, "현재 네트워크 정보", "DNS 서버 · 인터넷 검증 상태 · Private DNS 설정", "network_info", true)
        addToggle(advancedCard, "HTTPS 리디렉션 추적", "HTTP 301/302 뒤의 목적지 연결 확인", "redirect_trace", true)
        addToggle(advancedCard, "TCP 443 연결", "입력 도메인의 TCP 연결 성립 여부만 검사", "tcp_443", true)
        addToggle(advancedCard, "UDP STUN 응답", "공개 STUN 서버에 UDP 요청 후 응답 확인 (게임 서버 검사가 아님)", "udp_stun", true)
        addToggle(advancedCard, "Google DoH 비교", "기존 Cloudflare DoH와 별도 서비스 비교", "google_doh", true)
        root.addView(advancedCard)
        root.addView(space(14))

        val proxyCard = card()
        proxyCard.addView(label("프록시 옵션", 17f, white, true))
        proxyCard.addView(space(7))
        proxyCard.addView(label("프록시 경유 검사를 켜는 경우에만 사용됩니다. 신뢰할 수 있고 사용 허가된 서버만 입력하세요.", 12f, muted))
        proxyCard.addView(space(10))
        proxyField = input("proxy.example.org", prefs.getString("proxy_host", "") ?: "")
        proxyField.setSingleLine()
        proxyCard.addView(proxyField)
        proxyCard.addView(space(8))
        portField = input("8080", prefs.getString("proxy_port", "8080") ?: "8080")
        portField.inputType = InputType.TYPE_CLASS_NUMBER
        proxyCard.addView(portField)
        root.addView(proxyCard)
        root.addView(space(14))

        runButton = Button(this).apply {
            text = "선택한 진단 실행"
            isAllCaps = false
            textSize = 15f
            setTextColor(bg)
            background = rounded(accent, 14f)
            layoutParams = LinearLayout.LayoutParams(-1, dp(52))
            setOnClickListener { startChecks() }
        }
        root.addView(runButton)
        root.addView(space(12))
        val compareButton = Button(this).apply {
            text = "Wi-Fi / 모바일 데이터 결과 비교"
            isAllCaps = false
            textSize = 14f
            setTextColor(white)
            background = rounded(panelBg, 12f)
            layoutParams = LinearLayout.LayoutParams(-1, dp(48))
            setOnClickListener { showComparison() }
        }
        root.addView(compareButton)
        root.addView(space(10))
        val copyButton = Button(this).apply {
            text = "현재 결과 복사"
            isAllCaps = false
            textSize = 14f
            setTextColor(white)
            background = rounded(panelBg, 12f)
            layoutParams = LinearLayout.LayoutParams(-1, dp(48))
            setOnClickListener {
                val report = resultsText.text.toString()
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("SchoolNet network report", report))
                Toast.makeText(this@MainActivity, "결과를 복사했습니다", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(copyButton)
        root.addView(space(14))

        val resultsCard = card()
        resultsCard.addView(label("결과", 17f, white, true))
        resultsCard.addView(space(11))
        resultsText = label("아직 측정하지 않았습니다.", 14f, muted)
        resultsText.setTextIsSelectable(true)
        resultsCard.addView(resultsText)
        root.addView(resultsCard)
        root.addView(space(20))
        root.addView(label("v0.6  •  DNS 전용 분리 모드\nUDP STUN 성공/실패는 특정 게임 트래픽 허용/차단의 증거가 아닙니다. 앱별 로그인 통신을 관찰하거나 다른 앱의 트래픽을 우회하지 않습니다.", 12f, muted))
        setContentView(scroll)
    }

    private fun addToggle(
        parent: LinearLayout,
        title: String,
        description: String,
        key: String,
        defaultValue: Boolean
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(7), 0, dp(9))
        }
        val labelColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        labelColumn.addView(label(title, 15f, white, true))
        labelColumn.addView(space(3))
        labelColumn.addView(label(description, 12f, muted))
        row.addView(labelColumn)
        val toggle = Switch(this).apply {
            isChecked = prefs.getBoolean(key, defaultValue)
            contentDescription = title
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).apply()
            }
        }
        row.addView(toggle)
        parent.addView(row)
    }

    private fun startChecks() {
        val raw = hostField.text.toString().trim().trimEnd('.')
        val host = try {
            IDN.toASCII(raw, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.US)
        } catch (_: Exception) {
            ""
        }
        val valid = host.length in 4..253 && host.contains('.') &&
            host.split('.').all { it.isNotEmpty() && it.length <= 63 } &&
            host.matches(Regex("[a-z0-9.-]+"))
        if (!valid) {
            resultsText.text = "도메인 형식이 올바르지 않습니다."
            return
        }
        val pHost = proxyField.text.toString().trim()
        val pPort = portField.text.toString().trim().toIntOrNull()
        prefs.edit().putString("proxy_host", pHost)
            .putString("proxy_port", portField.text.toString().trim()).apply()
        val options = Options(
            prefs.getBoolean("system_dns", true),
            prefs.getBoolean("doh", false),
            prefs.getBoolean("direct", true),
            prefs.getBoolean("proxy", false),
            prefs.getBoolean("network_info", true),
            prefs.getBoolean("redirect_trace", true),
            prefs.getBoolean("tcp_443", true),
            prefs.getBoolean("udp_stun", true),
            prefs.getBoolean("google_doh", true),
            pHost,
            pPort
        )
        if (!options.systemDns && !options.doh && !options.direct && !options.proxy &&
            !options.networkInfo && !options.redirectTrace && !options.tcp443 &&
            !options.udpStun && !options.googleDoh) {
            resultsText.text = "켜진 기능이 없습니다. 검사할 항목을 하나 이상 선택하세요."
            return
        }
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(hostField.windowToken, 0)
        hostField.clearFocus()
        runButton.isEnabled = false
        runButton.text = "진단 진행 중…"
        resultsText.text = "선택한 검사 실행 중…"

        val networkCategory = currentNetworkCategory()
        worker.execute {
            val report = runChecks(host, options)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    resultsText.text = report
                    latestReport = report
                    if (networkCategory != null) {
                        prefs.edit().putString("report_" + networkCategory, report).apply()
                    }
                    runButton.isEnabled = true
                    runButton.text = "다시 측정"
                    refreshNetwork()
                }
            }
        }
    }

    private fun runChecks(host: String, settings: Options): String {
        val parts = mutableListOf("대상: " + host + "\n연결 유형: " +
            (currentNetworkCategory() ?: "기타/VPN"))
        if (settings.networkInfo) {
            parts.add(NetworkProbes.networkDescription(this))
        }
        if (settings.systemDns) {
            val start = System.nanoTime()
            try {
                val addresses = InetAddress.getAllByName(host)
                val ips = addresses.mapNotNull { it.hostAddress }.distinct()
                var report = "✓ 기본 DNS (" + elapsed(start) + "ms): " +
                    ips.take(4).joinToString(", ")
                if (addresses.any { it.isLoopbackAddress || it.isAnyLocalAddress }) {
                    report += "\n  ⚠ 루프백/로컬 응답. DNS 정책 또는 설정을 확인하세요."
                }
                parts.add(report)
            } catch (e: Exception) {
                parts.add("✕ 기본 DNS (" + elapsed(start) + "ms): " + e.javaClass.simpleName)
            }
        }
        if (settings.doh) {
            val start = System.nanoTime()
            var conn: HttpsURLConnection? = null
            try {
                val url = URL("https://cloudflare-dns.com/dns-query?name=" + host + "&type=A")
                conn = url.openConnection() as HttpsURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("Accept", "application/dns-json")
                val status = conn.responseCode
                if (status !in 200..299) throw IllegalStateException("HTTP " + status)
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val answers = json.optJSONArray("Answer")
                val ips = mutableListOf<String>()
                if (answers != null) {
                    for (i in 0 until answers.length()) {
                        val item = answers.optJSONObject(i)
                        if (item != null && item.optInt("type") == 1) {
                            ips.add(item.optString("data"))
                        }
                    }
                }
                parts.add("✓ DoH (" + elapsed(start) + "ms): " +
                    (if (ips.isEmpty()) "A 응답 없음 (DNS Status " + json.optInt("Status") + ")" else ips.take(4).joinToString(", ")))
            } catch (e: Exception) {
                parts.add("✕ DoH (" + elapsed(start) + "ms): " + e.javaClass.simpleName +
                    "\n  이 네트워크에서 DoH 서버에 연결할 수 없을 수 있습니다.")
            } finally {
                conn?.disconnect()
            }
        }
        if (settings.direct) {
            parts.add(checkHttps(host, null, "직접 HTTPS"))
        }
        if (settings.redirectTrace) {
            parts.add(NetworkProbes.redirectTrace(host))
        }
        if (settings.tcp443) {
            parts.add(NetworkProbes.tcp443(host))
        }
        if (settings.udpStun) {
            parts.add(NetworkProbes.udpStun())
        }
        if (settings.googleDoh) {
            parts.add(NetworkProbes.googleDoh(host))
        }
        if (settings.proxy) {
            val proxyValid = settings.proxyHost.matches(Regex("[A-Za-z0-9.-]+")) &&
                settings.proxyPort != null && settings.proxyPort in 1..65535
            if (!proxyValid) {
                parts.add("! 프록시 HTTPS: 올바른 호스트와 포트(1~65535)를 입력하세요.")
            } else {
                val proxy = Proxy(
                    Proxy.Type.HTTP,
                    InetSocketAddress(settings.proxyHost, settings.proxyPort!!)
                )
                parts.add(checkHttps(host, proxy, "프록시 HTTPS"))
            }
        }
        parts.add("\n결과 해석: TCP/HTTPS 성공은 실제 게임 로그인의 성공을 뜻하지 않습니다. " +
            "UDP STUN은 특정 게임 서버 테스트가 아닙니다. " +
            "Wi-Fi·모바일 데이터에서 동일한 설정으로 비교한 뒤 판단하세요.")
        return parts.joinToString("\n\n")
    }

    private fun checkHttps(host: String, proxy: Proxy?, label: String): String {
        val start = System.nanoTime()
        var conn: HttpsURLConnection? = null
        return try {
            conn = if (proxy == null) {
                URL("https://" + host + "/").openConnection() as HttpsURLConnection
            } else {
                URL("https://" + host + "/").openConnection(proxy) as HttpsURLConnection
            }
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = false
            conn.requestMethod = "HEAD"
            conn.setRequestProperty("User-Agent", "SchoolNetDiagnostic/0.2")
            val code = conn.responseCode
            "✓ " + label + " (" + elapsed(start) + "ms): HTTP " + code +
                "\n  TLS 연결과 서버 응답을 확인했습니다."
        } catch (e: Exception) {
            "✕ " + label + " (" + elapsed(start) + "ms): " + e.javaClass.simpleName
        } finally {
            conn?.disconnect()
        }
    }

    private fun currentNetworkCategory(): String? {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> null
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
            else -> null
        }
    }

    private fun showComparison() {
        val wifi = prefs.getString("report_wifi", null)
        val mobile = prefs.getString("report_mobile", null)
        val report = "Wi-Fi / 모바일 비교\n\n" +
            "학교 Wi-Fi:\n" + (wifi ?: "아직 측정한 결과 없음") +
            "\n\n------------------------\n\n" +
            "모바일 데이터:\n" + (mobile ?: "아직 측정한 결과 없음") +
            "\n\n두 네트워크에서 같은 도메인과 같은 설정을 사용해야 비교가 유효합니다."
        resultsText.text = report
        latestReport = report
    }

    private fun refreshNetwork() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val cap = cm.getNetworkCapabilities(cm.activeNetwork)
        statusText.text = when {
            cap == null -> "연결 확인 불가"
            cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN 연결"
            cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi 연결"
            cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "모바일 데이터 연결"
            cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "유선 연결"
            else -> "기타 네트워크"
        }
    }

    private fun elapsed(start: Long): Long = (System.nanoTime() - start) / 1_000_000L

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = rounded(panelBg, 18f)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(dp(3).toFloat(), 1f)
        }

    private fun input(hintValue: String, initial: String) = EditText(this).apply {
        setSingleLine(true)
        hint = hintValue
        setText(initial)
        setSelectAllOnFocus(true)
        setTextColor(white)
        setHintTextColor(muted)
        textSize = 15f
        setPadding(dp(13), 0, dp(13), 0)
        background = rounded(Color.rgb(37, 46, 71), 12f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        layoutParams = LinearLayout.LayoutParams(-1, dp(50))
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius.toInt()).toFloat()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
