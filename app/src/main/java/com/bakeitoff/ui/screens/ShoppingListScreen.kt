package com.bakeitoff.ui.screens

import android.content.ComponentName
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bakeitoff.MainActivity
import com.bakeitoff.R
import com.bakeitoff.data.model.Recipe
import com.bakeitoff.shopping.ShoppingEntry
import com.bakeitoff.shopping.ShoppingList
import com.bakeitoff.shopping.ShoppingListStore
import com.bakeitoff.viewmodel.RecipeViewModel

@Composable
fun ShoppingListScreen(viewModel: RecipeViewModel, onBack: () -> Unit) {
    val recipe by viewModel.selectedRecipe.collectAsState()
    // After the process is restored there may be no recipe selected; go back instead of
    // leaving a blank screen.
    LaunchedEffect(Unit) {
        if (recipe == null) onBack()
    }
    val current = recipe ?: return
    ShoppingListContent(recipe = current, onBack = onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoppingListContent(recipe: Recipe, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ShoppingListStore(context) }
    val recipeKey = recipe.id ?: recipe.title
    val entries = remember(recipe) { ShoppingList.entries(recipe) }
    val validKeys = remember(entries) {
        entries.filterIsInstance<ShoppingEntry.Item>().map { it.key }.toSet()
    }
    // Marks for ingredients that were since edited away are simply ignored.
    var have by remember(recipeKey, validKeys) {
        mutableStateOf(store.load(recipeKey).intersect(validKeys))
    }

    fun toggle(item: ShoppingEntry.Item) {
        have = if (item.key in have) have - item.key else have + item.key
        store.save(recipeKey, have)
    }

    val missing = ShoppingList.missing(entries, have)
    val missingCount = missing.count { it is ShoppingEntry.Item }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.lista_de_compras))
                        Text(
                            text = recipe.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.voltar))
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            have = emptySet()
                            store.save(recipeKey, have)
                        },
                        enabled = have.isNotEmpty()
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = stringResource(R.string.recomecar_lista))
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button(
                    onClick = { sendMissing(context, recipe, missing) },
                    enabled = missingCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .height(52.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (missingCount > 0) stringResource(R.string.enviar_o_que_falta, missingCount)
                        else stringResource(R.string.ja_tem_tudo)
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp)
        ) {
            item {
                SectionTitle(stringResource(R.string.o_que_tem_em_casa))
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.lista_de_compras_dica),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
            }

            entryItems(entries, have, onToggle = ::toggle)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
    )
}

private fun LazyListScope.entryItems(
    entries: List<ShoppingEntry>,
    have: Set<String>,
    onToggle: (ShoppingEntry.Item) -> Unit
) {
    entries.forEach { entry ->
        when (entry) {
            is ShoppingEntry.Heading -> item {
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                )
            }
            is ShoppingEntry.Item -> item(key = entry.key) {
                val checked = entry.key in have
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggle(entry) }
                ) {
                    Checkbox(checked = checked, onCheckedChange = { onToggle(entry) })
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (checked) TextDecoration.LineThrough else null,
                        color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}

private fun sendMissing(context: android.content.Context, recipe: Recipe, missing: List<ShoppingEntry>) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, ShoppingList.message(recipe.title, missing))
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.enviar_lista))
    // Bake It Off accepts shared text (links); sending the list to itself makes no sense.
    chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
    context.startActivity(chooser)
}
