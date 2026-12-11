package com.fridge.fridgeapp

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.room.withTransaction
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.databinding.ActivityRecipeDetailBinding
import com.fridge.fridgeapp.recipe.Recipe
import com.fridge.fridgeapp.recipe.RecipeCookingPlan
import com.fridge.fridgeapp.recipe.RecipeCookingPlanner
import com.fridge.fridgeapp.recipe.RecipeRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class RecipeDetailActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecipeDetailBinding
    private var recipe: Recipe? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.title = intent.getStringExtra(EXTRA_NAME).orEmpty()
        binding.tvMatch.text = getString(
            R.string.recipe_detail_match,
            intent.getIntExtra(EXTRA_MATCH, 0)
        )
        binding.tvIngredients.text = getString(
            R.string.recipe_detail_ingredients,
            intent.getStringExtra(EXTRA_INGREDIENTS).orEmpty()
        )
        binding.tvMissing.text = intent.getStringExtra(EXTRA_MISSING).orEmpty()
        binding.tvSteps.text = intent.getStringExtra(EXTRA_STEPS).orEmpty()

        recipe = RecipeRepository.findById(intent.getIntExtra(EXTRA_RECIPE_ID, 0))
        binding.btnStartCooking.isEnabled = recipe != null
        binding.btnStartCooking.setOnClickListener { prepareCooking() }
    }

    private fun prepareCooking() {
        val currentRecipe = recipe ?: return
        binding.btnStartCooking.isEnabled = false
        lifecycleScope.launch {
            runCatching {
                val foods = AppDatabase.getInstance(this@RecipeDetailActivity)
                    .foodDao()
                    .getAllFoodOnce()
                RecipeCookingPlanner.plan(currentRecipe, foods)
            }.onSuccess { plan ->
                if (plan.canCook) showCookingConfirmation(plan) else showShortages(plan)
            }.onFailure {
                Snackbar.make(binding.root, R.string.recipe_check_failed, Snackbar.LENGTH_LONG)
                    .show()
            }
            binding.btnStartCooking.isEnabled = true
        }
    }

    private fun showCookingConfirmation(plan: RecipeCookingPlan) {
        val consumption = plan.allocations.joinToString("\n") {
            getString(R.string.cooking_consumption_line, it.ingredientName, it.amount, it.foodName)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cooking_confirm_title)
            .setMessage(getString(R.string.cooking_confirm_message, consumption))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.cooking_confirm) { _, _ -> cook(plan) }
            .show()
    }

    private fun showShortages(plan: RecipeCookingPlan) {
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
            .setPositiveButton(R.string.got_it, null)
            .show()
    }

    private fun cook(plan: RecipeCookingPlan) {
        binding.btnStartCooking.isEnabled = false
        lifecycleScope.launch {
            val database = AppDatabase.getInstance(this@RecipeDetailActivity)
            runCatching {
                database.withTransaction {
                    val dao = database.foodDao()
                    plan.allocations.forEach {
                        dao.adjustFoodCount(it.foodId, -it.amount)
                    }
                }
            }.onSuccess {
                binding.tvMissing.setText(R.string.cooking_stock_updated)
                Snackbar.make(binding.root, R.string.cooking_success, Snackbar.LENGTH_LONG).show()
            }.onFailure {
                Snackbar.make(binding.root, R.string.cooking_failed, Snackbar.LENGTH_LONG).show()
            }
            binding.btnStartCooking.isEnabled = true
        }
    }

    companion object {
        const val EXTRA_RECIPE_ID = "recipe_id"
        const val EXTRA_NAME = "recipe_name"
        const val EXTRA_MATCH = "recipe_match"
        const val EXTRA_INGREDIENTS = "recipe_ingredients"
        const val EXTRA_MISSING = "recipe_missing"
        const val EXTRA_STEPS = "recipe_steps"
    }
}
