package io.schoolnet.diagnostics

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * All-app DNS-only split tunnel:
 * No application allowlist is configured, so Android applies the VPN DNS
 * configuration to every eligible app. Only 10.233.0.1/32 is routed into
 * the local TUN; ordinary app traffic stays on the underlying Wi-Fi.
 * This does NOT tunnel arbitrary traffic or bypass IP/port restrictions.
 */
class SplitDnsVpnService : VpnService() {
    companion object {
        const val ACTION_START = "io.schoolnet.diagnostics.START_DNS_TUN"
        const val ACTION_STOP = "io.schoolnet.diagnostics.STOP_DNS_TUN"
        const val EXTRA_ENDPOINT = "doh_endpoint"
        const val DEFAULT_ENDPOINT = "https://unfiltered.adguard-dns.com/dns-query"
        private const val CHANNEL_ID = "schoolnet_dns_v1"
        private const val NOTIFICATION_ID = 405

        @Volatile var running: Boolean = false
            private set
    }

    @Volatile private var active = false
    private var tun: ParcelFileDescriptor? = null
    private var ioThread: Thread? = null
    private val workers = Executors.newFixedThreadPool(4)
    private val prefs by lazy { getSharedPreferences("schoolnet_dns_tunnel", Context.MODE_PRIVATE) }

    private fun schoolWifi(): Network? {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val candidates = cm.allNetworks.filter { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
        // A Wi-Fi switch may create a new Android Network object.
        // Never reuse a Network obtained when the VPN was originally started.
        return candidates.firstOrNull { network ->
            cm.getNetworkCapabilities(network)?.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED
            ) == true
        } ?: candidates.firstOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            closeTunnel()
            setStatus("사용자가 DNS 분리를 중지했습니다.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        if (active) return START_STICKY

        val endpoint = intent.getStringExtra(EXTRA_ENDPOINT) ?: DEFAULT_ENDPOINT
        val validated = try {
            val url = URL(endpoint)
            url.protocol == "https" && !url.host.isNullOrBlank() &&
                url.userInfo == null && url.port in listOf(-1, 443)
        } catch (_: Exception) { false }

        val wifi = schoolWifi()
        if (!validated || wifi == null) {
            setStatus("시작 실패: HTTPS DNS 주소 또는 Wi-Fi 연결 확인")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            setStatus("1/4: 포그라운드 서비스 알림 시작 중")
            startForegroundNotification()
            setStatus("2/4: VPN 라우팅 설정 중")
            val builder = Builder()
                .setSession("SchoolNet")
                .setMtu(1500)
                // Android defaults the TUN fd to NON-BLOCKING. A 0-byte read
                // must never be mistaken for an automatic VPN shutdown.
                .setBlocking(true)
                // Preserve normal IPv6 game networking; only IPv4 DNS is tunneled.
                .allowFamily(android.system.OsConstants.AF_INET6)
                .addAddress("10.233.0.2", 32)
                .addDnsServer("10.233.0.1")
                .addRoute("10.233.0.1", 32)
                // An empty allowlist means ALL applications use this VPN DNS.
                // The sole /32 DNS route leaves other traffic on Wi-Fi.

            val mainIntent = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.setConfigureIntent(mainIntent)
            setStatus("3/4: Android VPN 인터페이스 생성 중")
            val device = builder.establish() ?: throw IOException("VPN TUN device not available")
            tun = device
            active = true
            running = true
            setStatus("연결됨")
            prefs.edit().putInt("queries", 0).putInt("failures", 0).apply()
            setStatus("4/4: DNS 패킷 처리 스레드 시작 중")
            setUnderlyingNetworks(arrayOf(wifi))
            ioThread = Thread({ runTunnel(device, endpoint) }, "SchoolNet-DNS-TUN").apply {
                isDaemon = true
                start()
            }
            setStatus("VPN 연결 성공 · TUN blocking read 대기 중")
        } catch (e: Exception) {
            closeTunnel()
            setStatus("시작 실패: " + e.javaClass.simpleName + ": " + (e.message ?: "원인 불명"))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "SchoolNet", NotificationManager.IMPORTANCE_LOW)
        )
        val content = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("SchoolNet")
            .setContentText("연결됨")
            .setOngoing(true)
            .setContentIntent(content)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun runTunnel(device: ParcelFileDescriptor, endpoint: String) {
        try {
            FileInputStream(device.fileDescriptor).use { input ->
                FileOutputStream(device.fileDescriptor).use { output ->
                    val buffer = ByteArray(32767)
                    while (active) {
                        val len = input.read(buffer)
                        if (len == 0) {
                            // Some devices may report an empty read even with
                            // a blocking TUN. Keep the tunnel alive without spinning.
                            Thread.sleep(25)
                            continue
                        }
                        if (len < 0) {
                            setStatus("TUN EOF: 읽기 스트림 종료 (active=" + active + ")")
                            break
                        }
                        val request = DnsPacketCodec.decode(buffer.copyOf(len)) ?: continue
                        workers.execute {
                            if (!active) return@execute
                            val answer = try {
                                resolveWithDoh(endpoint, request.query)
                            } catch (e: Exception) {
                                val error = e.javaClass.simpleName +
                                    (e.message?.take(70)?.let { ": $it" } ?: "")
                                prefs.edit()
                                    .putString("last_error", error)
                                    .putInt("failures", prefs.getInt("failures", 0) + 1)
                                    .apply()
                                DnsPacketCodec.servfail(request)
                            }
                            val response = DnsPacketCodec.response(request, answer)
                            try {
                                synchronized(output) {
                                    if (active) {
                                        output.write(response)
                                        prefs.edit().putInt(
                                            "queries", prefs.getInt("queries", 0) + 1
                                        ).apply()
                                    }
                                }
                            } catch (_: IOException) {
                                // TUN was closed during shutdown.
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (active) setStatus("DNS TUN 오류: " + e.javaClass.simpleName + ": " + (e.message ?: "원인 불명"))
        } finally {
            if (active && prefs.getString("status", "")?.startsWith("DNS TUN 오류") != true &&
                prefs.getString("status", "")?.startsWith("TUN EOF") != true) {
                setStatus("DNS TUN 종료: 읽기 루프에서 예기치 않게 빠져나옴")
            }
            closeTunnel()
            stopSelf()
        }
    }

    private fun resolveWithDoh(endpoint: String, dns: ByteArray): ByteArray {
        // A new SSID can mean a new Android Network. Re-evaluate every request;
        // never fall back to cellular if the Wi-Fi has gone away.
        val network = schoolWifi() ?: throw IOException("Wi-Fi connection unavailable")
        setUnderlyingNetworks(arrayOf(network))
        val conn = network.openConnection(URL(endpoint)) as HttpsURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 3500
            conn.readTimeout = 3500
            conn.setRequestProperty("Content-Type", "application/dns-message")
            conn.setRequestProperty("Accept", "application/dns-message")
            conn.outputStream.use { it.write(dns) }
            val code = conn.responseCode
            if (code != 200) throw IOException("DoH HTTP $code")
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size !in 12..1200) throw IOException("DNS response too large/invalid")
            return bytes
        } finally {
            conn.disconnect()
        }
    }

    private fun setStatus(value: String) {
        prefs.edit().putString("status", value).apply()
    }

    @Synchronized
    private fun closeTunnel() {
        if (!active && tun == null) {
            running = false
            return
        }
        active = false
        running = false
        try { tun?.close() } catch (_: Exception) { }
        tun = null
        // Do not erase the preceding error. A deliberate stop is recorded by ACTION_STOP.
    }

    override fun onRevoke() {
        setStatus("VPN 권한이 시스템에 의해 철회됨 (onRevoke)")
        closeTunnel()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        if (active) setStatus("Android 서비스 종료 호출됨 (onDestroy)")
        closeTunnel()
        workers.shutdownNow()
        super.onDestroy()
    }
}
