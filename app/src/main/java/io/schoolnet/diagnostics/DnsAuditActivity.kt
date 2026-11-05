package io.schoolnet.diagnostics

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.IDN
import java.net.InetAddress
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** Tests selected DNS resolvers without altering system DNS or any app's traffic. */
class DnsAuditActivity : Activity() {
    private val dark = Color.rgb(12, 16, 32)
    private val panel = Color.rgb(24, 31, 52)
    private val faded = Color.rgb(169, 182, 208)
    private val mint = Color.rgb(94, 210, 182)
    private val pool = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("schoolnet_dns_audit_v4", MODE_PRIVATE) }
    private lateinit var hostInput: EditText
    private lateinit var result: TextView
    private lateinit var status: TextView
    private lateinit var runButton: Button
    private lateinit var google: Switch
    private lateinit var cloudflare: Switch
    private lateinit var baseline: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark
        window.navigationBarColor = dark
        buildScreen()
        updateNetwork()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) updateNetwork()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply { setBackgroundColor(dark); isFillViewport = true }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(30))
        }
        scroll.addView(layout)
        layout.addView(button("← 기존 진단으로", false) { finish() })
        layout.addView(space(14))
        layout.addView(text("SCHOOLNET  /  DNS AUDIT", 12f, mint, true))
        layout.addView(space(7))
        layout.addView(text("DNS 차단 정밀 진단", 25f, Color.WHITE, true))
        layout.addView(space(8))
        layout.addView(text("학교 Wi-Fi와 모바일 데이터의 DNS 응답을 비교해 127.0.0.1 같은 차단형 응답을 자동으로 탐지합니다.", 13f, faded))
        layout.addView(space(15))
        val netCard = card()
        netCard.addView(text("현재 네트워크", 13f, faded))
        netCard.addView(space(5))
        status = text("확인 중", 18f, Color.WHITE, true)
        netCard.addView(status)
        layout.addView(netCard)
        layout.addView(space(13))
        val targetCard = card()
        targetCard.addView(text("검사할 도메인", 17f, Color.WHITE, true))
        targetCard.addView(space(10))
        hostInput = EditText(this).apply {
            setSingleLine(true)
            setText(prefs.getString("last_host", "game.brawlstarsgame.com"))
            setTextColor(Color.WHITE)
            textSize = 14f
            setSelectAllOnFocus(true)
            setPadding(dp(12), 0, dp(12), 0)
            background = shape(Color.rgb(38, 48, 72), 10)
            layoutParams = LinearLayout.LayoutParams(-1, dp(50))
        }
        targetCard.addView(hostInput)
        targetCard.addView(space(8))
        targetCard.addView(button("브롤스타즈 서버 도메인", false) { hostInput.setText("game.brawlstarsgame.com") })
        targetCard.addView(space(7))
        targetCard.addView(button("일반 사이트 대조군 github.com", false) { hostInput.setText("github.com") })
        layout.addView(targetCard)
        layout.addView(space(13))
        val options = card()
        options.addView(text("추가 조회 (개별 ON/OFF)", 17f, Color.WHITE, true))
        options.addView(space(8))
        google = toggle(options, "Google DoH", "암호화 DNS 비교, 기기 DNS 변경 아님", "google", true)
        cloudflare = toggle(options, "Cloudflare DoH", "암호화 DNS 비교, 학교망에서 실패할 수 있음", "cloudflare", true)
        baseline = toggle(options, "github.com 기본 DNS", "일반 사이트에 대한 대조 검사", "baseline", true)
        layout.addView(options)
        layout.addView(space(13))
        runButton = button("현재 네트워크에서 측정", true) { runTest() }
        layout.addView(runButton)
        layout.addView(space(8))
        layout.addView(button("같은 도메인 Wi-Fi / 데이터 비교", false) { compare() })
        layout.addView(space(8))
        layout.addView(button("결과 복사", false) {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("SchoolNet DNS results", result.text.toString()))
            Toast.makeText(this, "결과를 복사했습니다", Toast.LENGTH_SHORT).show()
        })
        layout.addView(space(13))
        val resultCard = card()
        resultCard.addView(text("분석 결과", 17f, Color.WHITE, true))
        resultCard.addView(space(9))
        result = text("학교 Wi-Fi에서 측정하고 모바일 데이터에서도 동일 도메인으로 측정해 주세요.", 14f, faded)
        result.setTextIsSelectable(true)
        resultCard.addView(result)
        layout.addView(resultCard)
        layout.addView(space(16))
        layout.addView(text("v0.4 · 네트워크 진단\n다른 앱의 트래픽을 우회하거나 DNS를 변경하지 않습니다. DoH 접근 실패만으로 게임 차단 원인을 확정하지 않습니다.", 12f, faded))
        setContentView(scroll)
    }

    private fun toggle(parent: LinearLayout, title: String, description: String, key: String, default: Boolean): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(5), 0, dp(10))
        }
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        labels.addView(text(title, 14f, Color.WHITE, true))
        labels.addView(text(description, 12f, faded))
        row.addView(labels)
        val control = Switch(this).apply {
            contentDescription = title
            isChecked = prefs.getBoolean(key, default)
            setOnCheckedChangeListener { _, enabled -> prefs.edit().putBoolean(key, enabled).apply() }
        }
        row.addView(control)
        parent.addView(row)
        return control
    }

    private fun networkInfo(): Pair<Network, String>? {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return null
        val caps = manager.getNetworkCapabilities(network) ?: return null
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> network to "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> network to "mobile"
            else -> null
        }
    }

    private fun updateNetwork() {
        status.text = when (networkInfo()?.second) {
            "wifi" -> "Wi-Fi (VPN 꺼짐)"
            "mobile" -> "모바일 데이터 (VPN 꺼짐)"
            else -> "VPN/기타 연결: 비교 측정 불가"
        }
    }

    private fun validatedHost(): String? {
        val host = try {
            IDN.toASCII(hostInput.text.toString().trim().trimEnd('.'), IDN.USE_STD3_ASCII_RULES)
                .lowercase(Locale.US)
        } catch (_: Exception) { return null }
        return host.takeIf {
            it.length in 4..253 && it.contains('.') && it.split('.').all { label ->
                label.length in 1..63 && label.matches(Regex("[a-z0-9-]+")) &&
                    !label.startsWith('-') && !label.endsWith('-')
            }
        }
    }

    private fun runTest() {
        val host = validatedHost()
        if (host == null) { result.text = "도메인 이름을 확인해 주세요."; return }
        val info = networkInfo()
        if (info == null) { result.text = "VPN을 끄고 Wi-Fi 또는 모바일 데이터에서 측정하세요."; return }
        val (network, category) = info
        val doGoogle = google.isChecked
        val doCloudflare = cloudflare.isChecked
        val doBaseline = baseline.isChecked
        prefs.edit().putString("last_host", host).apply()
        runButton.isEnabled = false
        runButton.text = "측정 중..."
        result.text = "시스템 DNS와 선택된 비교 서버를 조회하는 중..."
        pool.execute {
            val snapshot = DnsAuditEngine.collect(network, category, host, doGoogle, doCloudflare, doBaseline)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (networkInfo()?.first != network) {
                    result.text = "측정 중 네트워크가 변경되어 결과를 저장하지 않았습니다. 다시 측정해 주세요."
                } else {
                    prefs.edit().putString(recordKey(host, category), snapshot.toString()).apply()
                    result.text = DnsAuditEngine.format(snapshot)
                }
                runButton.isEnabled = true
                runButton.text = "다시 측정"
                updateNetwork()
            }
        }
    }

    private fun compare() {
        val host = validatedHost()
        if (host == null) { result.text = "도메인 이름을 확인해 주세요."; return }
        fun load(network: String): JSONObject? {
            val raw = prefs.getString(recordKey(host, network), null) ?: return null
            return try { JSONObject(raw) } catch (_: Exception) { null }
        }
        result.text = DnsAuditEngine.compare(host, load("wifi"), load("mobile"))
    }

    private fun recordKey(host: String, network: String): String = "dns_" + network + "_" + host

    private fun button(title: String, main: Boolean, onClick: () -> Unit): Button = Button(this).apply {
        text = title
        isAllCaps = false
        textSize = 14f
        setTextColor(if (main) dark else Color.WHITE)
        background = shape(if (main) mint else panel, 12)
        layoutParams = LinearLayout.LayoutParams(-1, dp(if (main) 52 else 45))
        setOnClickListener { onClick() }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = shape(panel, 16)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun space(height: Int): View = View(this).apply {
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

/** Keeps every measurement tied to its selected network and exact domain. */
object DnsAuditEngine {
    private fun ms(start: Long): Long = (System.nanoTime() - start) / 1_000_000L

    private fun result(addresses: List<String>, error: String?, duration: Long): JSONObject {
        return JSONObject()
            .put("addresses", JSONArray(addresses))
            .put("error", error ?: JSONObject.NULL)
            .put("ms", duration)
    }

    private fun system(network: Network, host: String): JSONObject {
        val start = System.nanoTime()
        return try {
            result(network.getAllByName(host).mapNotNull { it.hostAddress }.distinct(), null, ms(start))
        } catch (e: Exception) {
            result(emptyList(), e.javaClass.simpleName, ms(start))
        }
    }

    private fun remote(host: String, endpoint: String): JSONObject {
        val start = System.nanoTime()
        var conn: HttpsURLConnection? = null
        return try {
            conn = URL(endpoint + host + "&type=A").openConnection() as HttpsURLConnection
            conn.connectTimeout = 4500
            conn.readTimeout = 4500
            conn.setRequestProperty("Accept", "application/dns-json")
            val status = conn.responseCode
            if (status != 200) throw IllegalStateException("HTTP " + status)
            val data = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val ans = data.optJSONArray("Answer") ?: JSONArray()
            val ips = (0 until ans.length()).mapNotNull { ans.optJSONObject(it) }
                .filter { it.optInt("type") == 1 }.map { it.optString("data") }
                .filter { it.isNotEmpty() }.distinct()
            result(ips, if (ips.isEmpty()) "DNS 상태 " + data.optInt("Status") else null, ms(start))
        } catch (e: Exception) {
            result(emptyList(), e.javaClass.simpleName, ms(start))
        } finally { conn?.disconnect() }
    }

    fun collect(network: Network, category: String, host: String,
                google: Boolean, cloudflare: Boolean, baseline: Boolean): JSONObject {
        val system = system(network, host)
        val control = if (baseline && host != "github.com") system(network, "github.com") else null
        val fromGoogle = if (google) remote(host, "https://dns.google/resolve?name=") else null
        val fromCloudflare = if (cloudflare) remote(host, "https://cloudflare-dns.com/dns-query?name=") else null
        return JSONObject().put("host", host).put("network", category)
            .put("time", System.currentTimeMillis())
            .put("system", system)
            .put("control", control ?: JSONObject.NULL)
            .put("google", fromGoogle ?: JSONObject.NULL)
            .put("cloudflare", fromCloudflare ?: JSONObject.NULL)
    }

    private fun ips(record: JSONObject?): List<String> {
        val list = record?.optJSONArray("addresses") ?: return emptyList()
        return (0 until list.length()).map { list.optString(it) }
    }

    private fun sinkhole(ip: String): Boolean =
        ip.startsWith("127.") || ip == "0.0.0.0" || ip == "::1" || ip == "::"

    private fun hasPublic(list: List<String>): Boolean = list.any { ip ->
        if (sinkhole(ip)) false else try {
            val addr = InetAddress.getByName(ip)
            !addr.isAnyLocalAddress && !addr.isLoopbackAddress &&
                !addr.isLinkLocalAddress && !addr.isSiteLocalAddress && !addr.isMulticastAddress
        } catch (_: Exception) { false }
    }

    private fun allSinkhole(list: List<String>): Boolean =
        list.isNotEmpty() && list.all(::sinkhole)

    private fun line(label: String, record: JSONObject?): String {
        if (record == null) return label + ": 비활성/미측정"
        val addresses = ips(record)
        val detail = when {
            addresses.isNotEmpty() -> addresses.take(5).joinToString(", ")
            else -> "조회 실패: " + record.optString("error", "응답 없음")
        }
        return label + " (" + record.optLong("ms") + "ms): " + detail
    }

    private fun timestamp(epoch: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(epoch))

    fun format(snapshot: JSONObject): String {
        val system = snapshot.optJSONObject("system")
        val addresses = ips(system)
        val assessment = when {
            allSinkhole(addresses) -> "⚠ DNS 차단형 응답 강력 의심: 루프백/무효 주소만 반환."
            addresses.any(::sinkhole) -> "⚠ 일부 DNS 답변에 루프백/무효 주소 포함."
            addresses.isEmpty() -> "⚠ DNS 조회 실패: 오류 원인은 추가 확인 필요."
            hasPublic(addresses) -> "공인 주소가 반환됨. 게임 로그인 성공 여부는 별도."
            else -> "비공인 주소 응답. 내부 네트워크 용도인지 확인 필요."
        }
        return "대상: " + snapshot.optString("host") +
            "\n네트워크: " + snapshot.optString("network") +
            " / " + timestamp(snapshot.optLong("time")) +
            "\n\n" + line("시스템 DNS", system) +
            "\n" + assessment +
            "\n\n" + line("대조군 github.com", snapshot.optJSONObject("control")) +
            "\n" + line("Google DoH", snapshot.optJSONObject("google")) +
            "\n" + line("Cloudflare DoH", snapshot.optJSONObject("cloudflare")) +
            "\n\n판단 기준: 127.0.0.1은 기기 자체를 가리킵니다. 학교망 DNS 정책 또는 중간 장치의 응답 변경 정황이나, 정확한 차단 정책은 관리자 확인이 필요합니다." +
            "\nDoH는 읽기 전용 비교이며 게임이나 휴대폰의 DNS를 바꾸지 않습니다."
    }

    fun compare(host: String, wifi: JSONObject?, mobile: JSONObject?): String {
        val w = wifi?.optJSONObject("system")
        val m = mobile?.optJSONObject("system")
        val wa = ips(w)
        val ma = ips(m)
        val head = "DNS 비교: " + host + "\n\n" +
            (if (wifi == null) "Wi-Fi: 측정 없음" else line("Wi-Fi", w) + " (" + timestamp(wifi.optLong("time")) + ")") +
            "\n" + (if (mobile == null) "모바일: 측정 없음" else line("모바일", m) + " (" + timestamp(mobile.optLong("time")) + ")")
        val verdict = when {
            wifi == null || mobile == null -> "같은 도메인을 Wi-Fi와 모바일 데이터에서 각각 한 번 측정해 주세요."
            allSinkhole(wa) && hasPublic(ma) ->
                "● 강한 DNS 필터링 정황: Wi-Fi에서는 루프백/무효 주소만 반환하고 모바일 데이터에서는 공인 주소가 반환됐습니다."
            allSinkhole(wa) ->
                "⚠ Wi-Fi에서 DNS 차단형 응답 의심. 모바일 데이터에서 공인 IP 확인이 되지 않았습니다."
            wa.isEmpty() && hasPublic(ma) ->
                "⚠ Wi-Fi DNS 조회에 실패했지만 모바일 데이터는 성공했습니다. 실패 원인은 더 확인해야 합니다."
            hasPublic(wa) && hasPublic(ma) ->
                "두 네트워크 모두 공인 IP를 반환합니다. IP 차이만으로 차단을 판단하지 마세요 (CDN 차이 가능)."
            else -> "DNS 응답만으로 차단 유형을 확정하기 어렵습니다."
        }
        val dohNote = if (wifi != null && mobile != null) {
            val wd = listOf(wifi.optJSONObject("google"), wifi.optJSONObject("cloudflare"))
            val md = listOf(mobile.optJSONObject("google"), mobile.optJSONObject("cloudflare"))
            val difference = wd.indices.any { i ->
                val a = wd[i]; val b = md[i]
                a != null && b != null && ips(a).isEmpty() && ips(b).isNotEmpty()
            }
            if (difference) "\n\n참고: Wi-Fi에서 DoH 실패, 모바일에서는 DoH 성공. 게임 장애의 직접 원인이라고 단정할 수는 없습니다."
            else ""
        } else ""
        return head + "\n\n" + verdict + dohNote +
            "\n\n이 결과는 진단 근거입니다. DNS 설정 변경이나 학교의 접근 제한을 해제하지 않습니다."
    }
}
