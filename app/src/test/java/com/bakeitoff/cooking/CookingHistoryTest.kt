package com.bakeitoff.cooking

import com.bakeitoff.data.model.Recipe
import com.bakeitoff.data.notion.DateWrite
import com.bakeitoff.data.notion.NumberWrite
import com.bakeitoff.data.notion.UpdatePageRequest
import com.bakeitoff.data.notion.UpdateProperties
import com.bakeitoff.viewmodel.RecipeFilter
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CookingHistoryTest {

    private val today = LocalDate.of(2026, 12, 10)

    private fun recipe(title: String, last: String? = null, times: Int = 0, favorite: Boolean = false, status: String = "Não feito") =
        Recipe("id-$title", title, "1h", emptyList(), emptyList(), favorite = favorite, status = status, tags = emptyList(),
            lastCooked = last, timesCooked = times)

    @Test
    fun `relative time in Portuguese`() {
        assertEquals("hoje", CookingHistory.relative(today, today))
        assertEquals("ontem", CookingHistory.relative(today.minusDays(1), today))
        assertEquals("há 5 dias", CookingHistory.relative(today.minusDays(5), today))
        assertEquals("há 3 semanas", CookingHistory.relative(today.minusDays(21), today))
        assertEquals("há 4 meses", CookingHistory.relative(today.minusMonths(4), today))
        assertEquals("há 1 ano", CookingHistory.relative(today.minusMonths(13), today))
        assertEquals("há 2 anos", CookingHistory.relative(today.minusYears(2), today))
    }

    @Test
    fun `marking counts a batch, sets Feito, and ignores a second tap on the same day`() {
        val marked = CookingHistory.markCooked(recipe("Bolo", "2026-11-01", 2), today)!!
        assertEquals("2026-12-10", marked.lastCooked)
        assertEquals(3, marked.timesCooked)
        assertEquals("Feito", marked.status)
        assertNull(CookingHistory.markCooked(marked, today))
    }

    @Test
    fun `marking an older day counts but keeps the latest date`() {
        val marked = CookingHistory.markCooked(recipe("Bolo", "2026-12-08", 1), today.minusDays(10))!!
        assertEquals("2026-12-08", marked.lastCooked)
        assertEquals(2, marked.timesCooked)
    }

    @Test
    fun `saudade is 3 months or more, recent is 2 weeks or less, never cooked is neither`() {
        assertTrue(CookingHistory.isSaudade(recipe("a", today.minusDays(90).toString()), today))
        assertFalse(CookingHistory.isSaudade(recipe("b", today.minusDays(89).toString()), today))
        assertTrue(CookingHistory.isRecent(recipe("c", today.minusDays(14).toString()), today))
        assertFalse(CookingHistory.isRecent(recipe("d", today.minusDays(15).toString()), today))
        assertFalse(CookingHistory.isSaudade(recipe("e"), today))
        assertFalse(CookingHistory.isRecent(recipe("e"), today))
    }

    @Test
    fun `saudade filter lists the longest-forgotten first`() {
        val list = listOf(
            recipe("recente", today.minusDays(3).toString()),
            recipe("4 meses", today.minusMonths(4).toString()),
            recipe("1 ano", today.minusYears(1).toString()),
            recipe("nunca"),
            recipe("feito sem data", status = "Feito"),
            recipe("favorita sem data", status = "Feito", favorite = true),
        )
        val result = RecipeFilter.apply(list, "", emptySet(), false, null, CookingFilter.SAUDADE, today)
        assertEquals(listOf("1 ano", "4 meses", "favorita sem data", "feito sem data"), result.map { it.title })
        val recent = RecipeFilter.apply(list, "", emptySet(), false, null, CookingFilter.RECENT, today)
        assertEquals(listOf("recente"), recent.map { it.title })
    }

    @Test
    fun `notion payload writes the date, and an explicit null to clear it`() {
        val gson = Gson()
        val set = gson.toJson(UpdatePageRequest(UpdateProperties(lastCooked = DateWrite("2026-12-10"), timesCooked = NumberWrite(3))))
        assertEquals("""{"properties":{"Última vez que fiz":{"date":{"start":"2026-12-10"}},"Vezes que fiz":{"number":3}}}""", set)
        val clear = gson.toJson(UpdatePageRequest(UpdateProperties(lastCooked = DateWrite(null), timesCooked = NumberWrite(0))))
        assertEquals("""{"properties":{"Última vez que fiz":{"date":null},"Vezes que fiz":{"number":0}}}""", clear)
    }
}
