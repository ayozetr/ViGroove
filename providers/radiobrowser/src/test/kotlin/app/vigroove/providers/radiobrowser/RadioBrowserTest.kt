package app.vigroove.providers.radiobrowser

import kotlin.test.Test
import kotlin.test.assertEquals

class RadioBrowserTest {
    private fun station(name: String, url: String) = RadioBrowser.Station(name = name, url = url)

    private fun clean(vararg stations: RadioBrowser.Station) = namesAfterCleaning(stations.toList())

    private fun namesAfterCleaning(stations: List<RadioBrowser.Station>) =
        with(RadioBrowser) { stations.clean() }.map { it.name }

    @Test
    fun `keeps at most two stations of the same host`() {
        assertEquals(
            listOf("A", "B", "D"),
            clean(
                station("A", "http://net.example:8000/a"),
                station("B", "http://net.example/b"),
                station("C", "https://NET.example/c"),
                station("D", "http://other.example/d")
            )
        )
    }

    @Test
    fun `repeated addresses do not use up the places of their host`() {
        assertEquals(
            listOf("A", "B"),
            clean(
                station("A", "http://net.example/a"),
                station("A again", "http://net.example/a/"),
                station("B", "http://net.example/b")
            )
        )
    }

    @Test
    fun `unrelated stations on a shared host are all kept`() {
        val names = listOf("SER", "LOS40", "Dial", "Radiole")
        val stations = names.map { station(it, "https://playerservices.streamtheworld.com/$it.mp3") }
        assertEquals(names, namesAfterCleaning(stations))
        assertEquals(2, namesAfterCleaning(names.map { station(it, "http://notzeno.fm/$it") }).size)
    }

    @Test
    fun `drops keyword lists and stations without an address`() {
        assertEquals(
            listOf("Good"),
            clean(
                station("pop,rock,dance,latin,top,hits", "http://spam.example/a"),
                station("No address", ""),
                station("Good", "http://good.example/a")
            )
        )
    }
}
