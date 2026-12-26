package app.vigroove.android.utils

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaVolumesTest {
    private val candidates = listOf("local:1", "local:2")

    @Test
    fun `songs that disappeared are stale`() = assertEquals(
        listOf("local:2"),
        staleLocalSongs(candidates, found = setOf("local:1"), known = setOf("primary"), mounted = setOf("primary"))
    )

    @Test
    fun `nothing is stale while a known volume is missing`() = assertEquals(
        emptyList(),
        staleLocalSongs(
            candidates = candidates,
            found = setOf("local:1"),
            known = setOf("primary", "1234-ABCD"),
            mounted = setOf("primary")
        )
    )

    @Test
    fun `an empty scan removes nothing`() = assertEquals(
        emptyList(),
        staleLocalSongs(candidates, found = emptySet(), known = emptySet(), mounted = setOf("primary"))
    )
}
