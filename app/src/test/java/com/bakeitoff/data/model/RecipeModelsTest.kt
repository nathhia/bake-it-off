package com.bakeitoff.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins down Ingredient.displayText() — used by RecipeDetailScreen, RecipeEditDetailScreen,
 * ExtractedRecipePreview and NotionRepository to show/save "300 g de tomate-cereja" instead of
 * just "tomate-cereja". A freshly-extracted recipe still has quantity/unit as separate fields;
 * rendering just `item` (as RecipeDetailScreen used to) silently dropped them.
 */
class RecipeModelsTest {

    @Test
    fun `displayText combines quantity, unit and item`() {
        val ingredient = Ingredient(quantity = "300", unit = "g", item = "tomate-cereja")
        assertEquals("300 g de tomate-cereja", ingredient.displayText())
    }

    @Test
    fun `displayText falls back to item alone when quantity and unit are blank`() {
        val ingredient = Ingredient(quantity = "", unit = "", item = "sal a gosto")
        assertEquals("sal a gosto", ingredient.displayText())
    }

    @Test
    fun `displayText uses a space instead of de when the unit is empty but quantity is a count`() {
        val ingredient = Ingredient(quantity = "2", unit = "", item = "dentes de alho")
        assertEquals("2 dentes de alho", ingredient.displayText())
    }

    @Test
    fun `displayText handles quantities that are already words, like a gosto`() {
        val ingredient = Ingredient(quantity = "a gosto", unit = "", item = "azeite")
        assertEquals("a gosto de azeite", ingredient.displayText())
    }

    private fun recipe(title: String, ingredients: List<Ingredient>, steps: List<String>) =
        Recipe(id = null, title = title, prepTime = "", ingredients = ingredients, steps = steps, tags = emptyList())

    @Test
    fun `isCulinary is true for a real recipe`() {
        val r = recipe("Bolo de caneca", listOf(Ingredient("1", "", "ovo")), listOf("Misture"))
        assertEquals(true, r.isCulinary())
    }

    @Test
    fun `isCulinary is false when the AI flags non-food content`() {
        assertEquals(false, recipe(NON_CULINARY_TITLE, emptyList(), emptyList()).isCulinary())
    }

    @Test
    fun `isCulinary is false when nothing was extracted`() {
        assertEquals(false, recipe("Vídeo de dança", emptyList(), emptyList()).isCulinary())
    }
}
