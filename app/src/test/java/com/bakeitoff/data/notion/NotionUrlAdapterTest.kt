package com.bakeitoff.data.notion

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

class NotionUrlAdapterTest {

    private val gson = Gson()

    @Test
    fun `writes the url when present`() {
        assertEquals("""{"url":"https://x.com/a"}""", gson.toJson(NotionUrl("https://x.com/a")))
    }

    @Test
    fun `writes an explicit null so Notion clears the link`() {
        assertEquals("""{"url":null}""", gson.toJson(NotionUrl(null)))
    }

    @Test
    fun `reads back both shapes`() {
        assertEquals(NotionUrl("https://x.com/a"), gson.fromJson("""{"url":"https://x.com/a"}""", NotionUrl::class.java))
        assertEquals(NotionUrl(null), gson.fromJson("""{"url":null}""", NotionUrl::class.java))
    }
}
