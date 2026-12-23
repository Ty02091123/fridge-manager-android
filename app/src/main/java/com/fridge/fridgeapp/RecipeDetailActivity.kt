package com.fridge.fridgeapp

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.FavoriteRecipeEntity
import com.fridge.fridgeapp.databinding.ActivityRecipeDetailBinding
import com.fridge.fridgeapp.recipe.Recipe
import com.fridge.fridgeapp.recipe.RecipeCatalog
import com.fridge.fridgeapp.recipe.RecipeCookingPlan
import com.fridge.fridgeapp.recipe.RecipeCookingPlanner
import com.fridge.fridgeapp.repository.InventoryRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class RecipeDetailActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecipeDetailBinding
    private lateinit var database: AppDatabase
    private var baseRecipe: Recipe? = null
    private var servings = 2
    private var currentPlan: RecipeCookingPlan? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnServingsMinus.setOnClickListener {
            servings = (servings - 1).coerceAtLeast(1)
            renderRecipe()
        }
        binding.btnServingsPlus.setOnClickListener {
            servings = (servings + 1).coerceAtMost(20)
            renderRecipe()
        }
        binding.btnFavoriteDetail.setOnClickListener { toggleFavorite() }
        binding.btnEditDetail.setOnClickListener { editRecipe() }
        binding.btnStartCooking.setOnClickListener { cookCurrentRecipe() }
        loadRecipe()
    }

    override fun onResume() {
        super.onResume()
        if (baseRecipe != null) loadRecipe(resetServings = false)
    }

    private fun loadRecipe(resetServings: Boolean = true) {
        val recipeId = intent.getIntExtra(EXTRA_RECIPE_ID, 0)
        lifecycleScope.launch {
            val recipe = RecipeCatalog.findById(
                database.recipeDao(),
                database.favoriteRecipeDao(),
                recipeId
            )
            if (recipe == null) {
                Snackbar.make(binding.root, R.string.recipe_not_found, Snackbar.LENGTH_LONG).show()
                binding.btnStartCooking.isEnabled = false
                return@launch
            }
            baseRecipe = recipe
            if (resetServings) servings = recipe.baseServings
            renderRecipe()
        }
    }

    private fun renderRecipe() {
        val recipe = baseRecipe ?: return
        val scaled = recipe.scaledForServings(servings)
        binding.toolbar.title = scaled.name
        binding.tvServings.text = servings.toString()
        binding.btnFavoriteDetail.setText(
            if (recipe.isFavorite) R.string.recipe_favorited else R.string.recipe_favorite
        )
        binding.btnEditDetail.visibility = if (recipe.isCustom) View.VISIBLE else View.GONE
        binding.tvSteps.text = scaled.steps
        lifecycleScope.launch {
            val foods = database.foodDao().getAllFoodOnce()
            val plan = RecipeCookingPlanner.plan(scaled, foods)
            currentPlan = plan
            val required = scaled.requiredIngredients
            val ready = required.count { requirement ->
                plan.shortages.none { it.ingredientName == requirement.name }
            }
            val match = if (required.isEmpty()) 0 else ready * 100 / required.size
            binding.tvMatch.text = getString(R.string.recipe_detail_match, match)
            binding.tvIngredients.text = buildString {
                appendLine(
                    getString(
                        R.string.recipe_required_ingredients,
                        scaled.requiredIngredients.joinToString("、") {
                            getString(R.string.recipe_required_item, it.name, it.amount)
                        }
                    )
                )
                if (scaled.optionalIngredients.isNotEmpty()) {
                    append(
                        getString(
                            R.string.recipe_optional_ingredients,
                            scaled.optionalIngredients.joinToString("、") {
                                getString(R.string.recipe_required_item, it.name, it.amount)
                            }
                        )
                    )
                }
            }
            binding.tvMissing.text = if (plan.canCook) {
                getString(R.string.recipe_all_ingredients_ready)
            } else {
                getString(
                    R.string.recipe_missing_ingredients,
                    plan.shortages.joinToString("、") {
                        "${it.ingredientName}缺${(it.required - it.available).coerceAtLeast(1)}"
                    }
                )
            }
            val excluded = plan.shortages.filter { it.excludedAvailable > 0 }
            binding.tvExcludedIngredients.visibility =
                if (excluded.isEmpty()) View.GONE else View.VISIBLE
            binding.tvExcludedIngredients.text = getString(
                R.string.recipe_excluded_ingredients,
                excluded.joinToString("、") {
                    "${it.ingredientName}×${it.excludedAvailable}"
                }
            )
        }
    }

    private fun cookCurrentRecipe() {
        val recipe = baseRecipe?.scaledForServings(servings) ?: return
        binding.btnStartCooking.isEnabled = false
        lifecycleScope.launch {
            runCatching {
                InventoryRepository(database).cookRecipe(recipe, "菜谱烹饪")
            }.onSuccess { plan ->
                if (plan.canCook) {
                    Snackbar.make(binding.root, R.string.cooking_success, Snackbar.LENGTH_LONG).show()
                    renderRecipe()
                } else {
                    showShortages(recipe, plan)
                }
            }.onFailure {
                Snackbar.make(binding.root, R.string.cooking_failed, Snackbar.LENGTH_LONG).show()
            }
            binding.btnStartCooking.isEnabled = true
        }
    }

    private fun showShortages(recipe: Recipe, plan: RecipeCookingPlan) {
        val shortages = plan.shortages.joinToString("\n") {
            getString(
                R.string.cooking_shortage_line,
                it.ingredientName,
                it.required,
                it.available
            )
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cooking_shortage_title)
            .setMessage(getString(R.string.cooking_shortage_message, shortages))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add_missing_to_shopping) { _, _ ->
                lifecycleScope.launch {
                    InventoryRepository(database).addShortagesToShopping(recipe.name, plan.shortages)
                    Snackbar.make(
                        binding.root,
                        R.string.shortages_added_shopping,
                        Snackbar.LENGTH_LONG
                    ).show()
                }
            }.show()
    }

    private fun toggleFavorite() {
        val recipe = baseRecipe ?: return
        lifecycleScope.launch {
            val dao = database.favoriteRecipeDao()
            if (recipe.isFavorite) {
                dao.deleteByKey(recipe.recipeKey)
            } else {
                dao.insert(FavoriteRecipeEntity(recipe.recipeKey))
            }
            loadRecipe(resetServings = false)
        }
    }

    private fun editRecipe() {
        val recipe = baseRecipe ?: return
        if (!recipe.isCustom) return
        startActivity(
            Intent(this, RecipeFormActivity::class.java)
                .putExtra(RecipeFormActivity.EXTRA_RECIPE_ID, recipe.id)
        )
    }

    companion object {
        const val EXTRA_RECIPE_ID = "recipe_id"
    }
}
