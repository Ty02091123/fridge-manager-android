package com.fridge.fridgeapp

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.CustomRecipeEntity
import com.fridge.fridgeapp.databinding.ActivityRecipeFormBinding
import com.fridge.fridgeapp.recipe.RecipeCatalog
import com.fridge.fridgeapp.recipe.RecipeIngredientCodec
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class RecipeFormActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecipeFormBinding
    private lateinit var database: AppDatabase
    private var editingId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeFormBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        editingId = intent.getIntExtra(EXTRA_RECIPE_ID, 0)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.title = getString(
            if (editingId == 0) R.string.recipe_add else R.string.recipe_edit
        )
        binding.btnSaveRecipe.setOnClickListener { saveRecipe() }
        if (editingId >= RecipeCatalog.CUSTOM_ID_OFFSET) {
            lifecycleScope.launch {
                database.recipeDao().getById(editingId - RecipeCatalog.CUSTOM_ID_OFFSET)
                    ?.let(::populate)
            }
        }
    }

    private fun populate(entity: CustomRecipeEntity) {
        binding.etRecipeName.setText(entity.name)
        binding.etBaseServings.setText(entity.baseServings.toString())
        binding.etRequired.setText(
            RecipeIngredientCodec.decode(entity.requiredIngredientsData)
                .joinToString("\n") { "${it.name}:${it.amount}" }
        )
        binding.etOptional.setText(
            RecipeIngredientCodec.decode(entity.optionalIngredientsData)
                .joinToString("\n") { "${it.name}:${it.amount}" }
        )
        binding.etSteps.setText(entity.steps)
    }

    private fun saveRecipe() {
        val name = binding.etRecipeName.text?.toString()?.trim().orEmpty()
        val servings = binding.etBaseServings.text?.toString()?.toIntOrNull()?.coerceIn(1, 20)
        val requiredText = binding.etRequired.text?.toString().orEmpty()
        val optionalText = binding.etOptional.text?.toString().orEmpty()
        val steps = binding.etSteps.text?.toString()?.trim().orEmpty()
        val required = RecipeIngredientCodec.parseUserInput(requiredText)
        val optional = RecipeIngredientCodec.parseUserInput(optionalText)

        binding.tilRecipeName.error =
            if (name.isBlank()) getString(R.string.error_food_name) else null
        binding.tilRequired.error =
            if (required.isEmpty()) getString(R.string.recipe_ingredients_required) else null
        binding.tilSteps.error =
            if (steps.isBlank()) getString(R.string.recipe_steps_required) else null
        if (name.isBlank() || required.isEmpty() || steps.isBlank() || servings == null) return

        lifecycleScope.launch {
            runCatching {
                val existing = if (editingId >= RecipeCatalog.CUSTOM_ID_OFFSET) {
                    database.recipeDao().getById(editingId - RecipeCatalog.CUSTOM_ID_OFFSET)
                } else {
                    null
                }
                val entity = CustomRecipeEntity(
                    id = existing?.id ?: 0,
                    name = name,
                    requiredIngredientsData = RecipeIngredientCodec.encode(required),
                    optionalIngredientsData = RecipeIngredientCodec.encode(optional),
                    steps = steps,
                    baseServings = servings,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
                if (existing == null) {
                    database.recipeDao().insert(entity)
                } else {
                    database.recipeDao().update(entity)
                }
            }.onSuccess {
                setResult(RESULT_OK)
                finish()
            }.onFailure {
                Snackbar.make(binding.root, R.string.recipe_save_failed, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        const val EXTRA_RECIPE_ID = "custom_recipe_id"
    }
}
