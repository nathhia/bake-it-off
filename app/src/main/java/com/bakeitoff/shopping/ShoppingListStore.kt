package com.bakeitoff.shopping

import android.content.Context

/**
 * Remembers, per recipe, which ingredients she marked as "already have at home", so the list
 * is still there if she leaves the screen or closes the app. Lives only on the phone.
 */
class ShoppingListStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("shopping_lists", Context.MODE_PRIVATE)

    fun load(recipeKey: String): Set<String> =
        prefs.getStringSet(recipeKey, emptySet())?.toSet() ?: emptySet()

    fun save(recipeKey: String, have: Set<String>) {
        prefs.edit().apply {
            if (have.isEmpty()) remove(recipeKey) else putStringSet(recipeKey, HashSet(have))
        }.apply()
    }
}
