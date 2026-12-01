package com.bakeitoff.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkUtilsTest {

    @Test
    fun `pulls the link out of a TikTok caption`() {
        assertEquals(
            "https://vm.tiktok.com/ZMabc123/",
            extractFirstUrl("Olha essa receita! https://vm.tiktok.com/ZMabc123/ #bolo")
        )
    }

    @Test
    fun `keeps a bare link as is`() {
        assertEquals("https://www.instagram.com/reel/xyz/", extractFirstUrl("https://www.instagram.com/reel/xyz/"))
    }

    @Test
    fun `returns null when there is no link`() {
        assertNull(extractFirstUrl("só texto"))
    }
}
