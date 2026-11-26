package com.arflix.tv.network

import okhttp3.Dns
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Classic (UDP port 53) DNS resolver that queries user-supplied servers in order.
 *
 * Used by the "Custom DNS" provider: the user types plain IPv4 addresses (their own resolver,
 * Quad9, a Pi-hole…), which are regular DNS servers and not DNS-over-HTTPS endpoints, so
 * OkHttp's [okhttp3.dnsoverhttps.DnsOverHttps] cannot talk to them.
 *
 * Behaviour:
 * - Servers are tried in order; the next one is used only when the previous one did not answer
 *   (timeout, network error, SERVFAIL/REFUSED). An authoritative "no such host" (NXDOMAIN) from
 *   the first server is final.
 * - A records are asked first. AAAA is asked only when the host has no IPv4 address: TV boxes
 *   frequently have a broken IPv6 route, and OkHttp 4 tries addresses one after another, so
 *   handing it unusable IPv6 addresses first could stall connections.
 * - A truncated UDP answer is retried over TCP on the same server.
 * - Positive answers are cached for their TTL, clamped to [MIN_CACHE_TTL_S, MAX_CACHE_TTL_S].
 */
class UdpDns(
    servers: List<InetSocketAddress>,
    private val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    private val attemptsPerServer: Int = DEFAULT_ATTEMPTS,
    private val clock: () -> Long = System::currentTimeMillis
) : Dns {

    private val servers: List<InetSocketAddress> = servers.distinct()
    private val random = SecureRandom()
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private class CacheEntry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    init {
        require(this.servers.isNotEmpty()) { "UdpDns needs at least one server" }
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val name = hostname.trim().trimEnd('.').lowercase()
        if (name.isEmpty()) throw UnknownHostException("Empty hostname")
        if (isIpLiteral(name)) {
            // Literal addresses never need a network round trip.
            return listOf(InetAddress.getByName(name))
        }
        if (name == "localhost") return Dns.SYSTEM.lookup(name)

        val now = clock()
        cache[name]?.let { entry ->
            if (entry.expiresAtMs > now) return entry.addresses
            cache.remove(name)
        }

        var lastFailure: IOException? = null
        for (server in servers) {
            try {
                val answer = resolveOn(server, name)
                if (answer.addresses.isEmpty()) {
                    throw UnknownHostException("$hostname: no address (server ${server.label()})")
                }
                storeInCache(name, answer)
                return answer.addresses
            } catch (definitive: UnknownHostException) {
                // The server answered: the name does not exist. Asking the next one would only
                // reproduce the same result (or worse, a different view of the world).
                throw definitive
            } catch (failure: IOException) {
                lastFailure = failure
            }
        }
        throw UnknownHostException(
            "$hostname: no custom DNS server answered (${lastFailure?.message ?: "unknown error"})"
        ).apply { lastFailure?.let { initCause(it) } }
    }

    /** Clears cached answers (DNS server change). */
    fun clearCache() {
        cache.clear()
    }

    private fun storeInCache(name: String, answer: DnsMessage.Answer) {
        val ttlSeconds = answer.minTtlSeconds.coerceIn(MIN_CACHE_TTL_S, MAX_CACHE_TTL_S)
        if (cache.size >= MAX_CACHE_ENTRIES) cache.clear()
        cache[name] = CacheEntry(answer.addresses, clock() + ttlSeconds * 1000L)
    }

    /**
     * Resolves [name] on a single server.
     * @throws UnknownHostException the server answered NXDOMAIN (final).
     * @throws IOException the server did not give a usable answer (try the next one).
     */
    private fun resolveOn(server: InetSocketAddress, name: String): DnsMessage.Answer {
        val ipv4 = query(server, name, DnsMessage.TYPE_A)
        if (ipv4.addresses.isNotEmpty()) return ipv4
        val ipv6 = try {
            query(server, name, DnsMessage.TYPE_AAAA)
        } catch (_: UnknownHostException) {
            return ipv4
        }
        return ipv6
    }

    private fun query(server: InetSocketAddress, name: String, type: Int): DnsMessage.Answer {
        val id = random.nextInt(0x10000)
        val request = DnsMessage.buildQuery(id, name, type)
        var answer = sendUdp(server, request, id, type)
        if (answer.truncated) {
            answer = sendTcp(server, request, id, type)
        }
        when (answer.rcode) {
            DnsMessage.RCODE_NOERROR -> return answer
            DnsMessage.RCODE_NXDOMAIN -> throw UnknownHostException("$name: NXDOMAIN (server ${server.label()})")
            else -> throw IOException("DNS server ${server.label()} returned rcode=${answer.rcode} for $name")
        }
    }

    private fun sendUdp(server: InetSocketAddress, request: ByteArray, id: Int, type: Int): DnsMessage.Answer {
        var lastFailure: IOException? = null
        repeat(attemptsPerServer.coerceAtLeast(1)) {
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = timeoutMs
                    // A connected socket only accepts datagrams coming back from this server.
                    socket.connect(server)
                    socket.send(DatagramPacket(request, request.size))
                    val buffer = ByteArray(UDP_BUFFER_SIZE)
                    val deadline = clock() + timeoutMs
                    while (true) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val parsed = DnsMessage.parseResponse(buffer.copyOf(packet.length), id, type)
                        if (parsed != null) return parsed
                        // Stray datagram (wrong id): keep waiting for ours until the deadline.
                        val remaining = deadline - clock()
                        if (remaining <= 0) throw SocketTimeoutException("DNS answer timed out")
                        socket.soTimeout = remaining.toInt()
                    }
                }
            } catch (e: IOException) {
                lastFailure = e
            }
        }
        throw lastFailure ?: IOException("DNS query to ${server.label()} failed")
    }

    private fun sendTcp(server: InetSocketAddress, request: ByteArray, id: Int, type: Int): DnsMessage.Answer {
        Socket().use { socket ->
            socket.soTimeout = timeoutMs
            socket.connect(server, timeoutMs)
            val out = DataOutputStream(socket.getOutputStream())
            out.writeShort(request.size)
            out.write(request)
            out.flush()
            val input = DataInputStream(socket.getInputStream())
            val length = input.readUnsignedShort()
            val response = ByteArray(length)
            input.readFully(response)
            return DnsMessage.parseResponse(response, id, type)
                ?: throw IOException("Mismatched DNS answer over TCP from ${server.label()}")
        }
    }

    companion object {
        const val DNS_PORT = 53
        private const val DEFAULT_TIMEOUT_MS = 1500
        private const val DEFAULT_ATTEMPTS = 2
        private const val UDP_BUFFER_SIZE = 4096
        private const val MIN_CACHE_TTL_S = 30L
        private const val MAX_CACHE_TTL_S = 300L
        private const val MAX_CACHE_ENTRIES = 512

        /** Resolver for user-entered servers on the standard DNS port, in the given order. */
        fun forServers(addresses: List<InetAddress>): UdpDns =
            UdpDns(addresses.map { InetSocketAddress(it, DNS_PORT) })

        private fun InetSocketAddress.label(): String = "${address?.hostAddress ?: hostString}:$port"

        private fun isIpLiteral(host: String): Boolean = host.contains(':') || isValidIpv4Syntax(host)

        private fun isValidIpv4Syntax(value: String): Boolean {
            val parts = value.split('.')
            if (parts.size != 4) return false
            return parts.all { part ->
                part.isNotEmpty() && part.length <= 3 && part.all(Char::isDigit) &&
                    (part.length == 1 || part[0] != '0') && part.toInt() <= 255
            }
        }

        /**
         * Validates a user-entered DNS server address: dotted IPv4, each octet 0-255 without
         * leading zeros, and not an unusable address (0.0.0.0, broadcast, multicast).
         */
        fun isValidIpv4(value: String?): Boolean {
            val trimmed = value?.trim().orEmpty()
            if (!isValidIpv4Syntax(trimmed)) return false
            val first = trimmed.substringBefore('.').toInt()
            if (trimmed == "0.0.0.0" || trimmed == "255.255.255.255") return false
            if (first in 224..239) return false
            return true
        }

        /** Parses a validated IPv4 string into an address without any DNS lookup. */
        fun parseIpv4(value: String?): InetAddress? {
            val trimmed = value?.trim().orEmpty()
            if (!isValidIpv4(trimmed)) return null
            val bytes = trimmed.split('.').map { it.toInt().toByte() }.toByteArray()
            return InetAddress.getByAddress(bytes)
        }
    }
}

/** Minimal RFC 1035 message encoding/decoding for A/AAAA queries. */
internal object DnsMessage {
    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28
    private const val CLASS_IN = 1
    const val RCODE_NOERROR = 0
    const val RCODE_NXDOMAIN = 3

    class Answer(
        val rcode: Int,
        val truncated: Boolean,
        val addresses: List<InetAddress>,
        val minTtlSeconds: Long
    )

    fun buildQuery(id: Int, name: String, type: Int): ByteArray {
        val out = ByteArrayOutputStream(32 + name.length)
        val data = DataOutputStream(out)
        data.writeShort(id)
        data.writeShort(0x0100) // standard query, recursion desired
        data.writeShort(1) // QDCOUNT
        data.writeShort(0) // ANCOUNT
        data.writeShort(0) // NSCOUNT
        data.writeShort(0) // ARCOUNT
        writeName(data, name)
        data.writeShort(type)
        data.writeShort(CLASS_IN)
        data.flush()
        return out.toByteArray()
    }

    private fun writeName(data: DataOutputStream, name: String) {
        val labels = name.trimEnd('.').split('.')
        if (name.length > 253) throw UnknownHostException("Hostname too long: $name")
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.isEmpty() || bytes.size > 63) throw UnknownHostException("Invalid hostname: $name")
            data.writeByte(bytes.size)
            data.write(bytes)
        }
        data.writeByte(0)
    }

    /**
     * Parses a response to the query [expectedId]/[expectedType].
     * @return null when the message is not the answer to our query (wrong id, not a response).
     * @throws IOException when the message is malformed.
     */
    fun parseResponse(message: ByteArray, expectedId: Int, expectedType: Int): Answer? {
        if (message.size < 12) throw IOException("DNS answer too short")
        val id = readU16(message, 0)
        val flags = readU16(message, 2)
        if (id != expectedId || flags and 0x8000 == 0) return null
        val truncated = flags and 0x0200 != 0
        val rcode = flags and 0x000F
        val qdCount = readU16(message, 4)
        val anCount = readU16(message, 6)

        var offset = 12
        repeat(qdCount) {
            offset = skipName(message, offset)
            offset += 4 // QTYPE + QCLASS
            if (offset > message.size) throw IOException("Truncated DNS question")
        }

        val addresses = ArrayList<InetAddress>()
        var minTtl = Long.MAX_VALUE
        repeat(anCount) {
            offset = skipName(message, offset)
            if (offset + 10 > message.size) throw IOException("Truncated DNS record")
            val type = readU16(message, offset)
            val clazz = readU16(message, offset + 2)
            val ttl = readU32(message, offset + 4)
            val rdLength = readU16(message, offset + 8)
            offset += 10
            if (offset + rdLength > message.size) throw IOException("Truncated DNS record data")
            if (clazz == CLASS_IN && type == expectedType) {
                val expectedLength = if (type == TYPE_A) 4 else 16
                if (rdLength == expectedLength) {
                    addresses += InetAddress.getByAddress(message.copyOfRange(offset, offset + rdLength))
                    minTtl = minOf(minTtl, ttl)
                }
            } else if (clazz == CLASS_IN && type == TYPE_CNAME) {
                // The chain's TTL bounds how long the final address stays valid.
                minTtl = minOf(minTtl, ttl)
            }
            offset += rdLength
        }
        return Answer(
            rcode = rcode,
            truncated = truncated,
            addresses = addresses.distinct(),
            minTtlSeconds = if (minTtl == Long.MAX_VALUE) 0L else minTtl
        )
    }

    private fun skipName(message: ByteArray, start: Int): Int {
        var offset = start
        while (true) {
            if (offset >= message.size) throw IOException("Truncated DNS name")
            val length = message[offset].toInt() and 0xFF
            when {
                length == 0 -> return offset + 1
                length and 0xC0 == 0xC0 -> {
                    if (offset + 2 > message.size) throw IOException("Truncated DNS name pointer")
                    return offset + 2
                }
                length and 0xC0 != 0 -> throw IOException("Unsupported DNS label type")
                else -> offset += length + 1
            }
        }
    }

    private fun readU16(message: ByteArray, offset: Int): Int =
        ((message[offset].toInt() and 0xFF) shl 8) or (message[offset + 1].toInt() and 0xFF)

    private fun readU32(message: ByteArray, offset: Int): Long =
        (readU16(message, offset).toLong() shl 16) or readU16(message, offset + 2).toLong()
}
