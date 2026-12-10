package com.bakeitoff.viewmodel

import com.bakeitoff.cooking.CookingFilter
import com.bakeitoff.cooking.CookingHistory
import com.bakeitoff.data.model.Recipe
import java.time.LocalDate
import java.text.Normalizer

/**
 * Combines the text search with the tag, favorite and status filters.
 * Extracted from RecipeViewModel so it can be tested without instantiating
 * the whole ViewModel (which depends on Context/network via other classes).
 */
object RecipeFilter {

    fun apply(
        recipes: List<Recipe>,
        query: String,
        selectedTags: Set<String>,
        favoriteOnly: Boolean,
        status: String?,
        cooking: CookingFilter? = null,
        today: LocalDate = LocalDate.now()
    ): List<Recipe> {
        val cleanQuery = normalizeForSearch(query).lowercase()
        val searchTerms = if (cleanQuery.isBlank()) emptyList() else cleanQuery.split(" ")

        val filtered = recipes.filter { recipe ->
            val matchesSearch = if (searchTerms.isEmpty()) {
                true
            } else {
                val normalizedTitle = normalizeForSearch(recipe.title).lowercase()
                val normalizedTags = recipe.tags.map { normalizeForSearch(it).lowercase() }

                searchTerms.all { term ->
                    normalizedTitle.contains(term) || normalizedTags.any { normalizedTag -> normalizedTag.contains(term) }
                }
            }

            val matchesTags = selectedTags.all { tag -> recipe.tags.contains(tag) }
            val matchesFavorite = !favoriteOnly || recipe.favorite
            val matchesStatus = status == null || recipe.status == status

            val matchesCooking = when (cooking) {
                null -> true
                CookingFilter.SAUDADE -> CookingHistory.isSaudade(recipe, today)
                CookingFilter.RECENT -> CookingHistory.isRecent(recipe, today)
            }

            matchesSearch && matchesTags && matchesFavorite && matchesStatus && matchesCooking
        }

        // Saudade: the ones she hasn't cooked for the longest first; then the undated "Feito"
        // ones (favorites ahead).
        // Recentes: the latest first.
        return when (cooking) {
            null -> filtered
            CookingFilter.SAUDADE -> filtered.sortedWith(
                compareBy<Recipe> { CookingHistory.lastCookedDate(it) ?: LocalDate.MAX }
                    .thenByDescending { it.favorite }
            )
            CookingFilter.RECENT -> filtered.sortedByDescending { CookingHistory.lastCookedDate(it) }
        }
    }

    /**
     * Strips accents, turns hyphens into spaces and collapses double spaces —
     * so "não-fritar" and "nao fritar" match the same search.
     */
    fun normalizeForSearch(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        val withoutAccents = normalized.replace("\\p{Mn}+".toRegex(), "")
        val withoutHyphens = withoutAccents.replace("-", " ")
        return withoutHyphens.replace("\\s+".toRegex(), " ").trim()
    }
}
