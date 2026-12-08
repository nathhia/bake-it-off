package com.bakeitoff

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.bakeitoff.ui.screens.RecipeDetailScreen
import com.bakeitoff.ui.screens.RecipeListScreen
import com.bakeitoff.ui.screens.RecipeScreen
import com.bakeitoff.ui.screens.ShoppingListScreen
import com.bakeitoff.viewmodel.RecipeViewModel

@Composable
fun BakeItOffApp(viewModel: RecipeViewModel) {
    // This is the "engine" that controls navigation between screens
    val navController = rememberNavController()

    // A link shared from another app should land on the home form, even if she was
    // browsing the list or a recipe when she hit share. If she's editing a recipe, leaving
    // would discard her changes, so the link waits until she saves or cancels the edit.
    val context = LocalContext.current
    var isEditingRecipe by remember { mutableStateOf(false) }
    val sharedLink by viewModel.sharedLink.collectAsStateWithLifecycle()
    LaunchedEffect(sharedLink, isEditingRecipe) {
        if (sharedLink == null) return@LaunchedEffect
        if (isEditingRecipe) {
            Toast.makeText(context, R.string.link_guardado_durante_edicao, Toast.LENGTH_LONG).show()
        } else {
            navController.popBackStack("home", inclusive = false)
        }
    }

    NavHost(navController = navController, startDestination = "home") {

        // Route 1: Home screen (extraction)
        composable("home") {
            // Assuming the home screen is called RecipeScreen or InitialScreen
            RecipeScreen(
                viewModel = viewModel,
                // Pass a function that tells the button how to go to the list
                onNavigateToList = {
                    navController.navigate("recipe_list") {
                        launchSingleTop = true
                    }
                }
            )
        }

        // Route 2: Notion notebook screen
        composable("recipe_list") {
            RecipeListScreen(
                viewModel = viewModel,
                onRecipeClick = { clickedRecipe ->
                    // 1. Tell the ViewModel which recipe was clicked
                    viewModel.selectRecipe(clickedRecipe)
                    // 2. Navigate to the detail screen
                    navController.navigate("recipe_details")
                }
            )
        }

        // Route 3: The new detail screen!
        composable("recipe_details") {
            RecipeDetailScreen(
                viewModel = viewModel,
                isEditing = isEditingRecipe,
                onEditingChange = { isEditingRecipe = it },
                onBackClick = {
                    navController.popBackStack()
                },
                onShoppingListClick = {
                    navController.navigate("shopping_list") { launchSingleTop = true }
                }
            )
        }

        // Route 4: shopping list for the selected recipe
        composable("shopping_list") {
            ShoppingListScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
