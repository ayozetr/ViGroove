package app.vigroove.providers.piped

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InstanceUrlTest {
    private fun parse(input: String) = pipedInstanceUrl(input)?.let { Triple(it.protocol.name, it.host, it.port) }

    @Test
    fun `an address without a scheme goes over https`() {
        assertEquals(Triple("https", "piped.example.com", 443), parse(" piped.example.com/ "))
        assertEquals(Triple("https", "piped.example.com", 8443), parse("piped.example.com:8443"))
    }

    @Test
    fun `http to the internet is upgraded, to the local network it is not`() {
        assertEquals("https", parse("http://piped.example.com")?.first)
        assertEquals("https", parse("http://10.evil.example.com")?.first)
        assertEquals(Triple("http", "192.168.1.20", 8080), parse("http://192.168.1.20:8080"))
        assertEquals(Triple("http", "localhost", 3000), parse("http://localhost:3000"))
    }

    @Test
    fun `text that is not an address is rejected`() {
        assertNull(parse(""))
        assertNull(parse("https://"))
        assertNull(parse("my instance"))
    }
}
