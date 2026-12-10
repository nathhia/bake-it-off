package com.bakeitoff.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bakeitoff.R
import com.bakeitoff.cooking.CookingHistory
import com.bakeitoff.data.model.Recipe
import java.time.LocalDate

private const val DAY_MILLIS = 24L * 60 * 60 * 1000

/** "When did I last cook this?" box on the recipe screen, with the buttons to mark it. */
@Composable
fun CookedSection(
    recipe: Recipe,
    saving: Boolean,
    onCookedToday: () -> Unit,
    onPickDate: () -> Unit
) {
    val today = LocalDate.now()
    val last = CookingHistory.lastCookedDate(recipe)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (last == null) {
                Text(
                    text = stringResource(
                        if (CookingHistory.isDoneWithoutDate(recipe)) R.string.cozinhou_sem_data else R.string.cozinhou_nunca
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.cozinhou_ultima_vez,
                        CookingHistory.relative(last, today),
                        CookingHistory.shortDate(last)
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (recipe.timesCooked > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.cozinhou_vezes, recipe.timesCooked, recipe.timesCooked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(onClick = onCookedToday, enabled = !saving) {
                    if (saving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.cozinhei_hoje))
                }
                TextButton(onClick = onPickDate, enabled = !saving) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.outra_data))
                }
            }
        }
    }
}

/** Picks the day she cooked it (today or earlier — never the future). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookedDatePicker(onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    // The picker works in UTC-midnight millis; LocalDate.toEpochDay() lines up with that.
    val todayMillis = remember { LocalDate.now().toEpochDay() * DAY_MILLIS }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = todayMillis,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
            override fun isSelectableYear(year: Int) = year <= LocalDate.now().year
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / DAY_MILLIS)) } },
                enabled = state.selectedDateMillis != null
            ) { Text(stringResource(R.string.marcar)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancelar)) }
        }
    ) {
        DatePicker(
            state = state,
            title = {
                Text(
                    stringResource(R.string.quando_cozinhou),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            }
        )
    }
}
