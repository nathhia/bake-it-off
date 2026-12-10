package com.bakeitoff.cooking

import com.bakeitoff.data.model.Recipe
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * "When did I last cook this?" helpers. A mark means she cooked a batch that day — she often
 * eats the same batch for several days, so a mark is per batch, not per meal.
 */
object CookingHistory {

    /** Cooked longer ago than this → shows under "Saudade". */
    const val SAUDADE_DAYS = 90

    /** Cooked within this many days → shows under "Recentes" (a batch can last days). */
    const val RECENT_DAYS = 14

    private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun lastCookedDate(recipe: Recipe): LocalDate? =
        (recipe.lastCooked as String?)?.takeIf { it.length >= 10 }?.let {
            runCatching { LocalDate.parse(it.take(10)) }.getOrNull()
        }

    fun daysSince(recipe: Recipe, today: LocalDate): Long? =
        lastCookedDate(recipe)?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }

    /**
     * Not cooked for 3+ months — or marked "Feito" with no date at all: those were cooked
     * before the history existed, so most likely a long time ago.
     */
    fun isSaudade(recipe: Recipe, today: LocalDate): Boolean =
        daysSince(recipe, today)?.let { it >= SAUDADE_DAYS } ?: isDoneWithoutDate(recipe)

    fun isDoneWithoutDate(recipe: Recipe): Boolean =
        lastCookedDate(recipe) == null && (recipe.status as String?) == "Feito"

    fun isRecent(recipe: Recipe, today: LocalDate): Boolean =
        daysSince(recipe, today)?.let { it <= RECENT_DAYS } ?: false

    /** "hoje", "ontem", "há 5 dias", "há 3 semanas", "há 4 meses", "há 2 anos". */
    fun relative(date: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(date, today).coerceAtLeast(0)
        return when {
            days == 0L -> "hoje"
            days == 1L -> "ontem"
            days < 14 -> "há $days dias"
            days < 60 -> "há ${days / 7} semanas"
            days < 365 -> ChronoUnit.MONTHS.between(date, today).coerceAtLeast(2).let { "há $it meses" }
            else -> ChronoUnit.YEARS.between(date, today).let { if (it <= 1) "há 1 ano" else "há $it anos" }
        }
    }

    fun shortDate(date: LocalDate): String = date.format(SHORT_DATE)

    /**
     * The recipe after marking it cooked on [date]. Returns null if that day is already the
     * last mark (tapping twice shouldn't count the same batch twice). Marking an older day
     * still counts, but doesn't move "last time" backwards.
     */
    fun markCooked(recipe: Recipe, date: LocalDate): Recipe? {
        val last = lastCookedDate(recipe)
        if (last == date) return null
        val newLast = if (last != null && last.isAfter(date)) last else date
        return recipe.copy(
            lastCooked = newLast.toString(),
            timesCooked = recipe.timesCooked + 1,
            status = "Feito"
        )
    }
}

/** The list filters built on the cooked history. */
enum class CookingFilter { SAUDADE, RECENT }

sealed class CookResult {
    data class Marked(val previous: Recipe) : CookResult()
    data object AlreadyMarked : CookResult()
    data object Failed : CookResult()
}
