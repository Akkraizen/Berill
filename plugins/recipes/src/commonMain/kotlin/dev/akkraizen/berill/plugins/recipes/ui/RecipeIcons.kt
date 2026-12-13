package dev.akkraizen.berill.plugins.recipes.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.BreakfastDining
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.RamenDining
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.RiceBowl
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import dev.akkraizen.berill.plugins.recipes.data.RecipeCategory

val CATEGORY_ICONS: Map<RecipeCategory, ImageVector> = linkedMapOf(
  RecipeCategory.BREAKFAST to Icons.Outlined.BreakfastDining,
  RecipeCategory.SOUP to Icons.Outlined.RamenDining,
  RecipeCategory.MAIN to Icons.Outlined.DinnerDining,
  RecipeCategory.SIDE to Icons.Outlined.RiceBowl,
  RecipeCategory.SALAD to Icons.Outlined.Spa,
  RecipeCategory.SNACK to Icons.Outlined.LunchDining,
  RecipeCategory.BAKING to Icons.Outlined.BakeryDining,
  RecipeCategory.DESSERT to Icons.Outlined.Cake,
  RecipeCategory.DRINK to Icons.Outlined.LocalCafe,
  RecipeCategory.SAUCE to Icons.Outlined.WaterDrop,
)

fun categoryIcon(category: String?): ImageVector =
  CATEGORY_ICONS[RecipeCategory.parse(category)] ?: Icons.Outlined.Restaurant
