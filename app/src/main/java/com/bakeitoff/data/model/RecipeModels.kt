package com.bakeitoff.data.model

import com.google.gson.annotations.SerializedName

data class Recipe(
    val id: String?,
    @SerializedName("titulo") val title: String,
    @SerializedName("tempo_preparo") val prepTime: String,
    @SerializedName("ingredientes") val ingredients: List<Ingredient>,
    @SerializedName("passos") val steps: List<String>,
    @SerializedName("Favorito") val favorite: Boolean = false,
    @SerializedName(value = "Status") val status: String = "Não feito",
    @SerializedName("Link") val link: String? = null,
    @SerializedName("dicas_video") val videoTips: List<RecipeTip> = emptyList(),
    @SerializedName("tags") val tags: List<String>, // Also carries the recipe's tags!
    // When she last cooked it (ISO date, "2026-12-10") and how many batches so far. Stored in
    // Notion; the AI never fills these.
    val lastCooked: String? = null,
    val timesCooked: Int = 0
)

// Title the AI is told to return when the content isn't food (see the system instruction in
// RecipeExtractor, section 5).
const val NON_CULINARY_TITLE = "Conteúdo não culinário detectado"

/** Whether the AI actually found a recipe — only those get saved to Notion automatically. */
fun Recipe.isCulinary(): Boolean =
    title.trim() != NON_CULINARY_TITLE && (ingredients.isNotEmpty() || steps.isNotEmpty())

data class Ingredient(
    @SerializedName("quantidade") val quantity: String,
    @SerializedName("unidade") val unit: String,
    @SerializedName("item") val item: String,
    @SerializedName("secao") val section: String? = null
)

/**
 * Reassembles "300 g de tomate-cereja" from the separate quantity/unit/item fields Gemini
 * returns. Only worth combining for a freshly-extracted recipe still in memory: once a recipe
 * round-trips through Notion (a single merged rich-text column), quantity/unit collapse back
 * to "" and everything is already folded into item — see NotionRecipeMapper.parseIngredients.
 */
fun Ingredient.displayText(): String {
    // Deliberately cast to nullable: Gson can leave these null despite their non-null Kotlin
    // type when the AI omits a key (see RecipeJsonParser.sanitize) — same caveat as wherever
    // else these fields get read.
    val q = (quantity as String?)?.trim() ?: ""
    val u = (unit as String?)?.trim() ?: ""
    if (q.isEmpty() && u.isEmpty()) return item
    val connector = if (u.isNotEmpty() || q.any { it.isLetter() }) " de " else " "
    return "$q $u$connector$item".replace(Regex("\\s+"), " ").trim()
}

data class RecipeTip(
    @SerializedName("texto") val text: String,
    @SerializedName("fonte") val source: String, // e.g.: "Video", "IA", "Comunidade"
    @SerializedName("enriquecida") val enriched: Boolean // whether the AI added/expanded this tip
)
