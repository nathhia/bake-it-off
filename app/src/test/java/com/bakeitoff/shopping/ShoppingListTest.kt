package com.bakeitoff.shopping

import com.bakeitoff.data.model.Ingredient
import com.bakeitoff.data.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingListTest {

    private fun recipe(vararg ingredients: Ingredient) =
        Recipe(null, "Bolo", "1h", ingredients.toList(), emptyList(), tags = emptyList())

    private fun line(text: String) = Ingredient("", "", text)

    @Test
    fun `headings from Notion lines and items keep their subsection`() {
        val entries = ShoppingList.entries(
            recipe(line("Massa:"), line("2 ovos"), line("Cobertura:"), line("sal a gosto"))
        )
        assertEquals(
            listOf(
                ShoppingEntry.Heading("Massa"),
                ShoppingEntry.Item("2 ovos", "Massa", "Massa::2 ovos"),
                ShoppingEntry.Heading("Cobertura"),
                ShoppingEntry.Item("sal a gosto", "Cobertura", "Cobertura::sal a gosto"),
            ),
            entries
        )
    }

    @Test
    fun `headings from the section field of a fresh extraction`() {
        val entries = ShoppingList.entries(
            recipe(
                Ingredient("2", "xícaras", "farinha", "Massa"),
                Ingredient("1", "", "ovo", "Massa"),
                Ingredient("100", "g", "chocolate", "Cobertura"),
            )
        )
        assertEquals(
            listOf("Massa", "2 xícaras de farinha", "1 ovo", "Cobertura", "100 g de chocolate"),
            entries.map { if (it is ShoppingEntry.Heading) it.text else (it as ShoppingEntry.Item).text }
        )
    }

    @Test
    fun `missing drops items she has and headings left empty`() {
        val entries = ShoppingList.entries(
            recipe(line("Massa:"), line("2 ovos"), line("Cobertura:"), line("chocolate"), line("creme de leite"))
        )
        val missing = ShoppingList.missing(entries, setOf("Massa::2 ovos", "Cobertura::chocolate"))
        assertEquals(
            "🛒 *Lista de compras*\nBolo\n\n*Cobertura*\n• creme de leite",
            ShoppingList.message("Bolo", missing)
        )
    }

    @Test
    fun `message without subsections`() {
        val entries = ShoppingList.entries(recipe(line("2 ovos"), line("farinha")))
        assertEquals(
            "🛒 *Lista de compras*\nBolo\n\n• 2 ovos\n• farinha",
            ShoppingList.message("Bolo", ShoppingList.missing(entries, emptySet()))
        )
    }

    @Test
    fun `repeated line in the same subsection gets a distinct key`() {
        val keys = ShoppingList.entries(recipe(line("sal a gosto"), line("sal a gosto")))
            .map { (it as ShoppingEntry.Item).key }
        assertEquals(listOf("::sal a gosto", "::sal a gosto#2"), keys)
    }
}
