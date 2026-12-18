package com.fridge.fridgeapp

import android.os.Bundle
import android.content.Intent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.databinding.ActivityRecipeBinding
import com.fridge.fridgeapp.recipe.RecipeRepository
import com.fridge.fridgeapp.ui.RecipeAdapter
import kotlinx.coroutines.launch

class RecipeActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecipeBinding
    private val adapter = RecipeAdapter { recommendation ->
        val recipe = recommendation.recipe
        startActivity(
            Intent(this, RecipeDetailActivity::class.java).apply {
                putExtra(RecipeDetailActivity.EXTRA_RECIPE_ID, recipe.id)
                putExtra(RecipeDetailActivity.EXTRA_NAME, recipe.name)
                putExtra(
                    RecipeDetailActivity.EXTRA_MATCH,
                    (recommendation.score * 100).toInt()
                )
                putExtra(
                    RecipeDetailActivity.EXTRA_INGREDIENTS,
                    buildIngredientSummary(recommendation)
                )
                putExtra(
                    RecipeDetailActivity.EXTRA_MISSING,
                    if (recommendation.missingIngredients.isEmpty()) {
                        getString(R.string.recipe_all_ingredients_ready)
                    } else {
                        getString(
                            R.string.recipe_missing_ingredients,
                            recommendation.missingIngredients.joinToString("、")
                        )
                    }
                )
                putExtra(
                    RecipeDetailActivity.EXTRA_EXCLUDED,
                    recommendation.excludedIngredients.joinToString("、")
                )
                putExtra(RecipeDetailActivity.EXTRA_STEPS, recipe.steps)
            }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.rvRecipes.adapter = adapter
        binding.rvRecipes.layoutManager = LinearLayoutManager(this)

        val dao = AppDatabase.getInstance(this).foodDao()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.getAllFood().collect { foods ->
                    val recommendations = RecipeRepository.recommend(foods)
                    adapter.submitList(recommendations)
                    binding.emptyState.visibility =
                        if (recommendations.isEmpty()) View.VISIBLE else View.GONE
                    binding.tvEmptyHint.setText(
                        if (foods.isEmpty()) {
                            R.string.recipe_empty_hint
                        } else {
                            R.string.recipe_empty_available_hint
                        }
                    )
                }
            }
        }
    }

    private fun buildIngredientSummary(
        recommendation: com.fridge.fridgeapp.recipe.RecipeRecommendation
    ): String = buildString {
        append(
            getString(
                R.string.recipe_required_ingredients,
                recommendation.recipe.requiredIngredients.joinToString("、") {
                    getString(R.string.recipe_required_item, it.name, it.amount)
                }
            )
        )
        append("\n")
        append(
            getString(
                R.string.recipe_available_stock,
                recommendation.matchedIngredients.joinToString("、")
                    .ifEmpty { getString(R.string.recipe_no_usable_stock) }
            )
        )
        if (recommendation.partialIngredients.isNotEmpty()) {
            append("\n")
            append(
                getString(
                    R.string.recipe_partial_stock,
                    recommendation.partialIngredients.joinToString("、")
                )
            )
        }
    }
}
