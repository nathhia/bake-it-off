package com.bakeitoff.shopping

import com.bakeitoff.data.model.Ingredient
import com.bakeitoff.data.model.Recipe
import com.bakeitoff.data.model.displayText

/** One line of a recipe's shopping list: either a subsection title ("Cobertura") or an ingredient. */
sealed class ShoppingEntry {
    data class Heading(val text: String) : ShoppingEntry()

    /**
     * [key] identifies the item when remembering what she already has at home. It includes the
     * subsection, so "sal a gosto" in the dough and in the filling are separate items.
     */
    data class Item(val text: String, val heading: String?, val key: String) : ShoppingEntry()
}

object ShoppingList {

    /**
     * Turns the recipe's ingredients into list entries, in order. Subsections come either from
     * the ingredient's `section` (a freshly extracted recipe) or from a line like "Cobertura:"
     * with no amount (how they come back from Notion).
     */
    fun entries(recipe: Recipe): List<ShoppingEntry> {
        val result = mutableListOf<ShoppingEntry>()
        var currentHeading: String? = null
        val seenKeys = mutableMapOf<String, Int>()
        recipe.ingredients.forEach { ingredient ->
            val section = (ingredient.section as String?)?.trim()?.takeIf { it.isNotEmpty() }
            if (section != null && section != currentHeading) {
                currentHeading = section
                result += ShoppingEntry.Heading(section)
            }
            val heading = ingredient.asHeading()
            if (heading != null) {
                currentHeading = heading
                result += ShoppingEntry.Heading(heading)
                return@forEach
            }
            val text = ingredient.displayText().trim()
            if (text.isEmpty()) return@forEach
            // The screen uses the key to tell rows apart, so a line repeated in the same
            // subsection (e.g. "sal a gosto" twice) gets a numbered key.
            val baseKey = "${currentHeading.orEmpty()}::$text"
            val repeat = seenKeys.merge(baseKey, 1, Int::plus)!!
            val key = if (repeat == 1) baseKey else "$baseKey#$repeat"
            result += ShoppingEntry.Item(text, currentHeading, key)
        }
        return result
    }

    /**
     * The items still missing, keeping their subsection titles (a title with nothing missing
     * under it is dropped).
     */
    fun missing(entries: List<ShoppingEntry>, have: Set<String>): List<ShoppingEntry> {
        val result = mutableListOf<ShoppingEntry>()
        var pendingHeading: ShoppingEntry.Heading? = null
        entries.forEach { entry ->
            when (entry) {
                is ShoppingEntry.Heading -> pendingHeading = entry
                is ShoppingEntry.Item -> if (entry.key !in have) {
                    pendingHeading?.let { result += it }
                    pendingHeading = null
                    result += entry
                }
            }
        }
        return result
    }

    /** The message sent to WhatsApp & co. Asterisks make the text bold there. */
    fun message(recipeTitle: String, missing: List<ShoppingEntry>): String {
        val lines = mutableListOf("🛒 *Lista de compras*", recipeTitle.trim(), "")
        missing.forEachIndexed { index, entry ->
            when (entry) {
                is ShoppingEntry.Heading -> {
                    if (index > 0) lines += ""
                    lines += "*${entry.text}*"
                }
                is ShoppingEntry.Item -> lines += "• ${entry.text}"
            }
        }
        return lines.joinToString("\n").trimEnd()
    }

    private fun Ingredient.asHeading(): String? {
        val text = displayText().trim()
        val hasAmount = !(quantity as String?).isNullOrBlank() || !(unit as String?).isNullOrBlank()
        return if (!hasAmount && text.endsWith(":") && text.length > 1) text.dropLast(1).trim() else null
    }
}
