package io.schoolnet.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection

/**
 * Narrow diagnostic probes for user-approved domains and public test services.
 * These checks do not observe other apps or modify the device's traffic routing.
 */
object NetworkProbes {
    private fun ms(start: Long): Long = (System.nanoTime() - start) / 1_000_000

    private fun error(e: Exception): String {
        val message = e.message?.replace('\n', ' ')?.take(100).orEmpty()
        return e.javaClass.simpleName + (if (message.isNotEmpty()) " ($message)" else "")
    }

    fun networkDescription(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork ?: return "네트워크 정보: 활성 네트워크 없음"
        val caps = cm.getNetworkCapabilities(active)
        val lp = cm.getLinkProperties(active)
        val verified = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ?: false
        val captive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) ?: false
        val dns = lp?.dnsServers?.joinToString(", ") { it.hostAddress ?: "?" } ?: "확인 불가"
        val privateDns = if (Build.VERSION.SDK_INT >= 28 && lp != null) {
            if (lp.isPrivateDnsActive) "활성 (" + (lp.privateDnsServerName ?: "자동") + ")" else "비활성"
        } else "확인 불가"
        return "네트워크 환경\n" +
            "• 인터넷 검증: " + (if (verified) "확인됨" else "미확인") + "\n" +
            "• 캡티브 포털: " + (if (captive) "감지" else "감지되지 않음") + "\n" +
            "• 시스템 DNS: " + dns + "\n" +
            "• Android Private DNS: " + privateDns
    }

    fun tcp443(host: String): String {
        val start = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, 443), 4000)
            }
            "✓ TCP 443 (" + ms(start) + "ms): 연결 성공\n  TLS/게임 인증 성공을 뜻하지는 않습니다."
        } catch (e: Exception) {
            "✕ TCP 443 (" + ms(start) + "ms): " + error(e)
        }
    }

    fun googleDoh(host: String): String {
        val start = System.nanoTime()
        var conn: HttpsURLConnection? = null
        return try {
            conn = URL("https://dns.google/resolve?name=" + host + "&type=A")
                .openConnection() as HttpsURLConnection
            conn.connectTimeout = 4500
            conn.readTimeout = 4500
            conn.setRequestProperty("Accept", "application/dns-json")
            if (conn.responseCode != 200) {
                throw IllegalStateException("HTTP " + conn.responseCode)
            }
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val answers = json.optJSONArray("Answer")
            val ips = mutableListOf<String>()
            if (answers != null) {
                for (i in 0 until answers.length()) {
                    val answer = answers.optJSONObject(i)
                    if (answer != null && answer.optInt("type") == 1) {
                        ips.add(answer.optString("data"))
                    }
                }
            }
            "✓ Google DoH (" + ms(start) + "ms): " +
                (if (ips.isEmpty()) "A 응답 없음, 상태 " + json.optInt("Status") else ips.take(4).joinToString(", "))
        } catch (e: Exception) {
            "✕ Google DoH (" + ms(start) + "ms): " + error(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun redirectTrace(host: String): String {
        val start = System.nanoTime()
        val lines = mutableListOf<String>()
        var current = URL("https://" + host + "/")
        val visited = mutableSetOf<String>()
        return try {
            for (step in 0..3) {
                if (!visited.add(current.toExternalForm())) {
                    lines.add("↪ 리디렉션 반복 감지")
                    break
                }
                val conn = current.openConnection() as HttpsURLConnection
                try {
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = 4500
                    conn.readTimeout = 4500
                    conn.requestMethod = "HEAD"
                    conn.setRequestProperty("User-Agent", "SchoolNetDiagnostic/0.3")
                    val code = conn.responseCode
                    lines.add((step + 1).toString() + ". " + current.host + ": HTTP " + code)
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location")
                        if (location.isNullOrBlank()) {
                            lines.add("  Location 헤더 없음")
                            break
                        }
                        val next = URL(current, location)
                        if (next.protocol != "https") {
                            lines.add("  HTTPS 이외 이동은 추적하지 않음")
                            break
                        }
                        current = next
                    } else {
                        break
                    }
                } finally {
                    conn.disconnect()
                }
            }
            "✓ HTTPS 이동 추적 (" + ms(start) + "ms)\n" + lines.joinToString("\n") +
                "\n  웹 경로만 확인하며 게임 로그인 API 검사가 아닙니다."
        } catch (e: Exception) {
            "✕ HTTPS 이동 추적 (" + ms(start) + "ms)\n" +
                lines.joinToString("\n") + "\n  " + error(e)
        }
    }

    /** RFC 5389 STUN binding request sent to a public test endpoint via UDP. */
    fun udpStun(): String {
        val start = System.nanoTime()
        return try {
            val transaction = ByteArray(12)
            SecureRandom().nextBytes(transaction)
            val request = ByteArray(20)
            request[0] = 0x00
            request[1] = 0x01
            request[4] = 0x21
            request[5] = 0x12
            request[6] = 0xA4.toByte()
            request[7] = 0x42
            System.arraycopy(transaction, 0, request, 8, 12)
            val target = InetAddress.getByName("stun.l.google.com")
            DatagramSocket().use { socket ->
                socket.soTimeout = 3500
                socket.send(DatagramPacket(request, request.size, target, 19302))
                val buffer = ByteArray(1024)
                val response = DatagramPacket(buffer, buffer.size)
                socket.receive(response)
                val valid = response.length >= 20 &&
                    buffer[0] == 0x01.toByte() && buffer[1] == 0x01.toByte() &&
                    buffer[4] == request[4] && buffer[5] == request[5] &&
                    buffer[6] == request[6] && buffer[7] == request[7] &&
                    (0 until 12).all { buffer[8 + it] == transaction[it] }
                if (!valid) throw IllegalStateException("예상과 다른 STUN 응답")
            }
            "✓ UDP STUN 19302 (" + ms(start) + "ms): UDP 요청과 응답 확인\n" +
                "  이 결과만으로 게임용 UDP 포트 허용 여부를 알 수 없습니다."
        } catch (e: Exception) {
            "✕ UDP STUN 19302 (" + ms(start) + "ms): " + error(e) + "\n" +
                "  서버 장애·UDP 제한·DNS/라우팅 문제를 구분하지 못합니다."
        }
    }
}
