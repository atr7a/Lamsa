package com.lamsa.agent.vpn

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * WP-10 no-root system VPN: a DNS-filtering VPN (personalDNSfilter/rethink style).
 *
 * The TUN interface only routes the VPN's own DNS address, so every app's DNS queries land here:
 * - ad/tracking domains are sinkholed locally (blocklist in [VpnConfigStore])
 * - everything else is resolved over DoH (AdGuard / Cloudflare / NextDNS / Google / custom)
 * - per-app bypass via [android.net.VpnService.addDisallowedApplication]
 *
 * The service is strictly opt-in: it runs only while the user (or the gated `vpn_*` tools) turned
 * it on, and never routes general traffic — only DNS.
 */
class LamsaVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private val http = OkHttpClient.Builder()
        .callTimeout(5, TimeUnit.SECONDS)
        .build()
    private lateinit var config: VpnConfigStore

    override fun onCreate() {
        super.onCreate()
        config = VpnConfigStore(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        if (!config.enabled) {
            stopVpn()
            return START_NOT_STICKY
        }
        startVpn()
        return START_STICKY
    }

    override fun onRevoke() {
        config.enabled = false
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    @Synchronized
    private fun startVpn() {
        if (tun != null) return
        val builder = Builder()
            .setSession("Lamsa DNS VPN")
            .addAddress(VPN_ADDRESS, 32)
            .addDnsServer(VPN_DNS)
            .addRoute(VPN_ADDRESS, 32)
        config.bypassPackages().forEach { pkg ->
            runCatching { builder.addDisallowedApplication(pkg) }
        }
        tun = try {
            builder.establish()
        } catch (e: Exception) {
            null
        }
        val fd = tun ?: return
        tunnelUp = true
        worker = Thread {
            serve(fd)
        }.apply { name = "lamsa-vpn-dns"; start() }
    }

    @Synchronized
    private fun stopVpn() {
        tunnelUp = false
        worker?.interrupt()
        worker = null
        runCatching { tun?.close() }
        tun = null
    }

    /** Reads IP packets from the TUN device; answers intercepted DNS queries, drops the rest. */
    private fun serve(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buffer = ByteArray(32 * 1024)
        while (!Thread.currentThread().isInterrupted) {
            val length = try {
                input.read(buffer)
            } catch (e: Exception) {
                break
            }
            if (length < 28) continue
            val packet = buffer.copyOf(length)
            if (!isDnsQuery(packet)) continue
            val dnsPayload = packet.copyOfRange(28, packet.size)
            val response = runCatching {
                DnsProxyEngine.handleDnsQuery(dnsPayload, config) { query -> forwardOverDoh(query) }
            }.getOrNull() ?: continue
            val reply = buildUdpResponse(packet, response)
            runCatching { output.write(reply) }
        }
    }

    private fun forwardOverDoh(query: ByteArray): ByteArray? {
        val url = config.dohUrl()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-message")
            .post(query.toRequestBody("application/dns-message".toMediaType()))
            .build()
        return runCatching {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.bytes()
            }
        }.getOrNull()
    }

    private fun isDnsQuery(packet: ByteArray): Boolean {
        val version = (packet[0].toInt() shr 4) and 0xF
        if (version != 4) return false
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return false // UDP only
        val dstPort = ((packet[22].toInt() and 0xFF) shl 8) or (packet[23].toInt() and 0xFF)
        return dstPort == 53
    }

    /** Builds the IPv4+UDP response packet sent back through the TUN device. */
    private fun buildUdpResponse(queryPacket: ByteArray, dnsResponse: ByteArray): ByteArray {
        val srcIp = queryPacket.copyOfRange(12, 16)
        val dstIp = queryPacket.copyOfRange(16, 20)
        val srcPort = ((queryPacket[20].toInt() and 0xFF) shl 8) or (queryPacket[21].toInt() and 0xFF)
        val totalLength = 20 + 8 + dnsResponse.size

        val out = ByteArray(totalLength)
        out[0] = 0x45.toByte()
        out[1] = 0
        out[2] = (totalLength shr 8).toByte()
        out[3] = (totalLength and 0xFF).toByte()
        out[4] = queryPacket[4]
        out[5] = queryPacket[5]
        out[6] = 0x40.toByte() // Don't Fragment
        out[7] = 0
        out[8] = 64
        out[9] = 17 // UDP
        srcIp.copyInto(out, 12)
        dstIp.copyInto(out, 16)
        out[20] = 0; out[21] = 53 // source port 53 (the VPN DNS)
        out[22] = (srcPort shr 8).toByte()
        out[23] = (srcPort and 0xFF).toByte()
        val udpLength = 8 + dnsResponse.size
        out[24] = (udpLength shr 8).toByte()
        out[25] = (udpLength and 0xFF).toByte()
        out[26] = 0; out[27] = 0 // UDP checksum optional over IPv4
        dnsResponse.copyInto(out, 28)
        var sum = 0L
        for (i in 0 until 20 step 2) {
            sum += ((out[i].toInt() and 0xFF) shl 8) or (out[i + 1].toInt() and 0xFF)
        }
        while (sum > 0xFFFF) sum = (sum and 0xFFFF) + (sum shr 16)
        val checksum = (sum.inv().toLong() and 0xFFFF).toInt()
        out[10] = (checksum shr 8).toByte()
        out[11] = (checksum and 0xFF).toByte()
        return out
    }

    companion object {
        const val ACTION_STOP = "com.lamsa.agent.vpn.STOP"
        const val VPN_ADDRESS = "10.111.222.1"
        const val VPN_DNS = "10.111.222.3"

        /** Live tunnel state: true only while the TUN interface is established and serving DNS. */
        @Volatile
        var tunnelUp: Boolean = false
            private set
    }
}
