package com.arflix.tv.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

class UdpDnsTest {

    private val loopback: InetAddress = InetAddress.getByName("127.0.0.1")
    private val servers = mutableListOf<FakeDnsServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    // ── IPv4 validation ──────────────────────────────────────────────────────

    @Test
    fun `accepts well formed public and private addresses`() {
        listOf("1.1.1.1", "9.9.9.9", "192.168.1.254", "10.0.0.1", "149.112.112.112", " 8.8.8.8 ")
            .forEach { assertTrue(it, UdpDns.isValidIpv4(it)) }
    }

    @Test
    fun `rejects malformed or unusable addresses`() {
        listOf(
            null, "", "1.1.1", "1.1.1.1.1", "256.1.1.1", "01.1.1.1", "1..1.1", "a.b.c.d",
            "1.1.1.1.", "0.0.0.0", "255.255.255.255", "224.0.0.1", "-1.1.1.1", "1,1,1,1"
        ).forEach { assertFalse(it.toString(), UdpDns.isValidIpv4(it)) }
    }

    @Test
    fun `parseIpv4 never performs a lookup and keeps the octets`() {
        assertEquals("9.9.9.9", UdpDns.parseIpv4("9.9.9.9")?.hostAddress)
        assertNull(UdpDns.parseIpv4("example.com"))
    }

    // ── Message encoding / decoding ──────────────────────────────────────────

    @Test
    fun `query is a recursive single question for the name`() {
        val query = DnsMessage.buildQuery(0x1234, "api.example.com", DnsMessage.TYPE_A)
        assertEquals(0x12, query[0].toInt() and 0xFF)
        assertEquals(0x34, query[1].toInt() and 0xFF)
        assertEquals(0x01, query[2].toInt()) // RD
        assertEquals(1, query[5].toInt()) // QDCOUNT
        val name = query.copyOfRange(12, query.size - 4)
        assertEquals("\u0003api\u0007example\u0003com\u0000", String(name, Charsets.US_ASCII))
    }

    @Test
    fun `parses A records behind a CNAME with compressed names`() {
        val query = DnsMessage.buildQuery(7, "www.example.com", DnsMessage.TYPE_A)
        val response = FakeDnsServer.response(
            query,
            records = listOf(
                Record(DnsMessage.TYPE_CNAME, 120, byteArrayOf(0xC0.toByte(), 0x0C)),
                Record(DnsMessage.TYPE_A, 60, byteArrayOf(93, 184.toByte(), 216.toByte(), 34)),
                Record(DnsMessage.TYPE_A, 300, byteArrayOf(93, 184.toByte(), 216.toByte(), 35))
            )
        )
        val answer = DnsMessage.parseResponse(response, 7, DnsMessage.TYPE_A)!!
        assertEquals(listOf("93.184.216.34", "93.184.216.35"), answer.addresses.map { it.hostAddress })
        assertEquals(60L, answer.minTtlSeconds)
        assertEquals(DnsMessage.RCODE_NOERROR, answer.rcode)
        assertFalse(answer.truncated)
    }

    @Test
    fun `ignores answers to another query id`() {
        val query = DnsMessage.buildQuery(7, "example.com", DnsMessage.TYPE_A)
        val response = FakeDnsServer.response(query, listOf(Record(DnsMessage.TYPE_A, 60, byteArrayOf(1, 2, 3, 4))))
        assertNull(DnsMessage.parseResponse(response, 8, DnsMessage.TYPE_A))
    }

    @Test
    fun `reads rcode and truncation flag`() {
        val query = DnsMessage.buildQuery(9, "missing.example", DnsMessage.TYPE_A)
        val nx = DnsMessage.parseResponse(FakeDnsServer.response(query, emptyList(), rcode = 3), 9, DnsMessage.TYPE_A)!!
        assertEquals(DnsMessage.RCODE_NXDOMAIN, nx.rcode)
        val tc = DnsMessage.parseResponse(FakeDnsServer.response(query, emptyList(), truncated = true), 9, DnsMessage.TYPE_A)!!
        assertTrue(tc.truncated)
    }

    // ── Resolution against local fake servers ────────────────────────────────

    @Test
    fun `resolves through the primary server`() {
        val primary = server { Reply.Address(byteArrayOf(10, 1, 2, 3)) }
        val secondary = server { Reply.Address(byteArrayOf(10, 9, 9, 9)) }
        val dns = UdpDns(listOf(primary.address, secondary.address), timeoutMs = 500, attemptsPerServer = 1)

        assertEquals(listOf("10.1.2.3"), dns.lookup("media.example.com").map { it.hostAddress })
        assertEquals(0, secondary.queries.get())
    }

    @Test
    fun `falls back to the secondary server when the primary does not answer`() {
        val silent = server { Reply.Silent }
        val secondary = server { Reply.Address(byteArrayOf(10, 9, 9, 9)) }
        val dns = UdpDns(listOf(silent.address, secondary.address), timeoutMs = 200, attemptsPerServer = 1)

        assertEquals(listOf("10.9.9.9"), dns.lookup("media.example.com").map { it.hostAddress })
        assertTrue(silent.queries.get() >= 1)
    }

    @Test
    fun `falls back to the secondary server on SERVFAIL`() {
        val failing = server { Reply.Rcode(2) }
        val secondary = server { Reply.Address(byteArrayOf(10, 9, 9, 9)) }
        val dns = UdpDns(listOf(failing.address, secondary.address), timeoutMs = 500, attemptsPerServer = 1)

        assertEquals(listOf("10.9.9.9"), dns.lookup("media.example.com").map { it.hostAddress })
    }

    @Test
    fun `NXDOMAIN from the primary is final`() {
        val primary = server { Reply.Rcode(3) }
        val secondary = server { Reply.Address(byteArrayOf(10, 9, 9, 9)) }
        val dns = UdpDns(listOf(primary.address, secondary.address), timeoutMs = 500, attemptsPerServer = 1)

        assertThrows(UnknownHostException::class.java) { dns.lookup("missing.example.com") }
        assertEquals(0, secondary.queries.get())
    }

    @Test
    fun `throws UnknownHostException when no server answers`() {
        val a = server { Reply.Silent }
        val b = server { Reply.Silent }
        val dns = UdpDns(listOf(a.address, b.address), timeoutMs = 150, attemptsPerServer = 1)

        assertThrows(UnknownHostException::class.java) { dns.lookup("media.example.com") }
    }

    @Test
    fun `caches answers within their TTL`() {
        var now = 1_000_000L
        val primary = server { Reply.Address(byteArrayOf(10, 1, 2, 3)) }
        val dns = UdpDns(listOf(primary.address), timeoutMs = 500, attemptsPerServer = 1, clock = { now })

        dns.lookup("media.example.com")
        dns.lookup("MEDIA.example.com.")
        assertEquals(1, primary.queries.get())

        now += 61_000L // fake server TTL is 60 s
        dns.lookup("media.example.com")
        assertEquals(2, primary.queries.get())
    }

    @Test
    fun `IP literals are returned without any query`() {
        val primary = server { Reply.Address(byteArrayOf(10, 1, 2, 3)) }
        val dns = UdpDns(listOf(primary.address), timeoutMs = 500, attemptsPerServer = 1)

        assertEquals(listOf("192.168.1.10"), dns.lookup("192.168.1.10").map { it.hostAddress })
        assertEquals(0, primary.queries.get())
    }

    // ── Fake server ──────────────────────────────────────────────────────────

    private fun server(reply: () -> Reply): FakeDnsServer =
        FakeDnsServer(loopback, reply).also { servers += it }

    sealed class Reply {
        data object Silent : Reply()
        class Rcode(val code: Int) : Reply()
        class Address(val ipv4: ByteArray) : Reply()
    }

    class Record(val type: Int, val ttl: Int, val data: ByteArray)

    class FakeDnsServer(bindAddress: InetAddress, private val reply: () -> Reply) : AutoCloseable {
        private val socket = DatagramSocket(0, bindAddress)
        val address = InetSocketAddress(bindAddress, socket.localPort)
        val queries = AtomicInteger()

        private val thread = Thread {
            val buffer = ByteArray(512)
            while (!socket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: Exception) {
                    return@Thread
                }
                queries.incrementAndGet()
                val query = buffer.copyOf(packet.length)
                val type = ((query[query.size - 4].toInt() and 0xFF) shl 8) or (query[query.size - 3].toInt() and 0xFF)
                val bytes = when (val r = reply()) {
                    Reply.Silent -> null
                    is Reply.Rcode -> response(query, emptyList(), rcode = r.code)
                    is Reply.Address -> response(
                        query,
                        if (type == DnsMessage.TYPE_A) listOf(Record(DnsMessage.TYPE_A, 60, r.ipv4)) else emptyList()
                    )
                } ?: continue
                socket.send(DatagramPacket(bytes, bytes.size, packet.socketAddress))
            }
        }.apply {
            isDaemon = true
            start()
        }

        override fun close() {
            socket.close()
            thread.join(1_000)
        }

        companion object {
            /** Builds a response echoing [query]'s id and question, answers pointing at the question name. */
            fun response(query: ByteArray, records: List<Record>, rcode: Int = 0, truncated: Boolean = false): ByteArray {
                val out = ByteArrayOutputStream()
                val data = DataOutputStream(out)
                data.write(query, 0, 2) // id
                var flags = 0x8180 or rcode
                if (truncated) flags = flags or 0x0200
                data.writeShort(flags)
                data.writeShort(1)
                data.writeShort(records.size)
                data.writeShort(0)
                data.writeShort(0)
                data.write(query, 12, query.size - 12) // question
                records.forEach { record ->
                    data.writeShort(0xC00C) // pointer to the question name
                    data.writeShort(record.type)
                    data.writeShort(1)
                    data.writeInt(record.ttl)
                    data.writeShort(record.data.size)
                    data.write(record.data)
                }
                data.flush()
                return out.toByteArray()
            }
        }
    }
}
