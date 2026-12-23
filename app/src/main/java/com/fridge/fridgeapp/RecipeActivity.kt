package com.fridge.fridgeapp

import android.os.Bundle
import android.content.Intent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.FavoriteRecipeEntity
import com.fridge.fridgeapp.databinding.ActivityRecipeBinding
import com.fridge.fridgeapp.recipe.Recipe
import com.fridge.fridgeapp.recipe.RecipeCatalog
import com.fridge.fridgeapp.recipe.RecipeRecommendation
import com.fridge.fridgeapp.recipe.RecipeRepository
import com.fridge.fridgeapp.ui.RecipeAdapter
import com.fridge.fridgeapp.database.Food
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class RecipeActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecipeBinding
    private lateinit var database: AppDatabase
    private var allFoods: List<Food> = emptyList()
    private var allRecipes: List<Recipe> = emptyList()
    private val adapter = RecipeAdapter(::openDetails, ::toggleFavorite, ::editRecipe)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.rvRecipes.adapter = adapter
        binding.rvRecipes.layoutManager = LinearLayoutManager(this)

        binding.btnAddRecipe.setOnClickListener {
            startActivity(Intent(this, RecipeFormActivity::class.java))
        }
        binding.etRecipeSearch.doAfterTextChanged { renderRecipes() }
        binding.chipFavoriteOnly.setOnCheckedChangeListener { _, _ -> renderRecipes() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    database.foodDao().getAllFood(),
                    RecipeCatalog.observe(database.recipeDao(), database.favoriteRecipeDao())
                ) { foods, recipes -> foods to recipes }.collect { (foods, recipes) ->
                    allFoods = foods
                    allRecipes = recipes
                    renderRecipes()
                }
            }
        }
    }

    private fun renderRecipes() {
        val query = binding.etRecipeSearch.text?.toString()?.trim().orEmpty()
        val favoriteOnly = binding.chipFavoriteOnly.isChecked
        val recommended = RecipeRepository.recommend(allFoods, allRecipes)
        val shownIds = recommended.map { it.recipe.id }.toMutableSet()
        val extra = allRecipes.filter { recipe ->
            recipe.id !in shownIds && (
                recipe.isCustom || recipe.isFavorite ||
                    (query.isNotBlank() && recipeMatchesQuery(recipe, query))
                )
        }.map { recipe ->
            RecipeRecommendation(
                recipe = recipe,
                matchedIngredients = emptyList(),
                partialIngredients = emptyList(),
                missingIngredients = recipe.requiredIngredients.map { it.name },
                excludedIngredients = emptyList(),
                score = 0.0,
                usesExpiringFood = false
            )
        }
        val filtered = (recommended + extra).filter { item ->
            (!favoriteOnly || item.recipe.isFavorite) &&
                (query.isBlank() || recipeMatchesQuery(item.recipe, query))
        }.distinctBy { it.recipe.id }
        adapter.submitList(filtered)
        binding.emptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        binding.tvEmptyHint.setText(
            if (allFoods.isEmpty() && allRecipes.none { it.isCustom || it.isFavorite }) {
                R.string.recipe_empty_hint
            } else {
                R.string.recipe_empty_available_hint
            }
        )
    }

    private fun recipeMatchesQuery(recipe: Recipe, query: String): Boolean =
        recipe.name.contains(query, ignoreCase = true) ||
            recipe.requiredIngredients.any { it.name.contains(query, ignoreCase = true) }

    private fun openDetails(recommendation: RecipeRecommendation) {
        startActivity(
            Intent(this, RecipeDetailActivity::class.java)
                .putExtra(RecipeDetailActivity.EXTRA_RECIPE_ID, recommendation.recipe.id)
        )
    }

    private fun toggleFavorite(recommendation: RecipeRecommendation) {
        val recipe = recommendation.recipe
        lifecycleScope.launch {
            val dao = database.favoriteRecipeDao()
            if (recipe.isFavorite) {
                dao.deleteByKey(recipe.recipeKey)
            } else {
                dao.insert(FavoriteRecipeEntity(recipe.recipeKey))
            }
        }
    }

    private fun editRecipe(recommendation: RecipeRecommendation) {
        if (!recommendation.recipe.isCustom) return
        startActivity(
            Intent(this, RecipeFormActivity::class.java)
                .putExtra(RecipeFormActivity.EXTRA_RECIPE_ID, recommendation.recipe.id)
        )
    }
}
