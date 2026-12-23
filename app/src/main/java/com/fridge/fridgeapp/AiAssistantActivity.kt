package com.fridge.fridgeapp

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fridge.fridgeapp.ai.AiMealPlan
import com.fridge.fridgeapp.ai.AiRecipeDraft
import com.fridge.fridgeapp.ai.AiService
import com.fridge.fridgeapp.ai.SecureApiKeyStore
import com.fridge.fridgeapp.database.AppDatabase
import com.fridge.fridgeapp.database.CustomRecipeEntity
import com.fridge.fridgeapp.databinding.ActivityAiAssistantBinding
import com.fridge.fridgeapp.recipe.IngredientRequirement
import com.fridge.fridgeapp.recipe.MealPlan
import com.fridge.fridgeapp.recipe.MealPlanPlanner
import com.fridge.fridgeapp.recipe.Recipe
import com.fridge.fridgeapp.recipe.RecipeCatalog
import com.fridge.fridgeapp.recipe.RecipeIngredientCodec
import com.fridge.fridgeapp.repository.InventoryRepository
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class AiAssistantActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAiAssistantBinding
    private lateinit var database: AppDatabase
    private lateinit var repository: InventoryRepository
    private lateinit var keyStore: SecureApiKeyStore
    private val aiService = AiService()
    private var mode = Mode.MEAL_PLAN
    private var currentRecipes: List<Recipe> = emptyList()
    private var currentMealPlan: MealPlan? = null
    private var currentDraft: AiRecipeDraft? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAiAssistantBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AppDatabase.getInstance(this)
        repository = InventoryRepository(database)
        keyStore = SecureApiKeyStore(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.setOnMenuItemClickListener {
            if (it.itemId == R.id.action_ai_settings) {
                startActivity(Intent(this, AiSettingsActivity::class.java))
                true
            } else {
                false
            }
        }
        binding.toolbar.inflateMenu(R.menu.menu_ai)
        setupModes()
        setupQuickPrompts()
        binding.btnGenerate.setOnClickListener { generate() }
        binding.btnApply.setOnClickListener { applyResult() }
        binding.btnOpenLocal.setOnClickListener {
            startActivity(Intent(this, RecipeActivity::class.java))
        }
    }

    private fun setupModes() {
        binding.toggleMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            mode = if (checkedId == R.id.btn_mode_recipe) Mode.RECIPE else Mode.MEAL_PLAN
            binding.chipQuickGroup.visibility =
                if (mode == Mode.MEAL_PLAN) View.VISIBLE else View.GONE
            binding.tilPrompt.hint = getString(
                if (mode == Mode.MEAL_PLAN) R.string.ai_meal_prompt_hint
                else R.string.ai_recipe_prompt_hint
            )
            binding.btnApply.setText(
                if (mode == Mode.MEAL_PLAN) R.string.ai_apply_meal
                else R.string.ai_save_recipe
            )
            binding.tvResult.text = getString(R.string.ai_result_placeholder)
            binding.btnApply.isEnabled = false
            currentMealPlan = null
            currentDraft = null
        }
    }

    private fun setupQuickPrompts() {
        binding.chipQuickDue.setOnClickListener {
            binding.etPrompt.setText(R.string.ai_prompt_due)
        }
        binding.chipQuickLight.setOnClickListener {
            binding.etPrompt.setText(R.string.ai_prompt_light)
        }
        binding.chipQuickParty.setOnClickListener {
            binding.etPrompt.setText(R.string.ai_prompt_party)
        }
    }

    private fun generate() {
        val key = keyStore.load()
        if (key.isNullOrBlank()) {
            Snackbar.make(binding.root, R.string.ai_key_missing, Snackbar.LENGTH_LONG)
                .setAction(R.string.go_to_settings) {
                    startActivity(Intent(this, AiSettingsActivity::class.java))
                }.show()
            return
        }
        val prompt = binding.etPrompt.text?.toString()?.trim().orEmpty()
        if (prompt.isBlank()) {
            binding.tilPrompt.error = getString(R.string.ai_prompt_required)
            return
        }
        binding.tilPrompt.error = null
        setBusy(true)
        lifecycleScope.launch {
            runCatching {
                if (mode == Mode.MEAL_PLAN) {
                    val foods = database.foodDao().getAllFoodOnce()
                    val recipes = RecipeCatalog.allOnce(
                        database.recipeDao(),
                        database.favoriteRecipeDao()
                    )
                    val result = aiService.planMeals(key, prompt, foods, recipes)
                    val selected = result.meals.mapNotNull { selection ->
                        recipes.firstOrNull { it.id == selection.recipeId }
                            ?.scaledForServings(selection.servings)
                    }
                    val plan = MealPlanPlanner.plan(selected, foods)
                    Triple(result, selected, plan)
                } else {
                    val draft = aiService.generateRecipe(key, prompt)
                    Triple(draft, emptyList(), null)
                }
            }.onSuccess { outcome ->
                if (mode == Mode.MEAL_PLAN) {
                    @Suppress("UNCHECKED_CAST")
                    val aiPlan = outcome.first as AiMealPlan
                    currentRecipes = outcome.second
                    currentMealPlan = outcome.third
                    renderMealPlan(aiPlan, outcome.second, outcome.third ?: return@onSuccess)
                } else {
                    val draft = outcome.first as AiRecipeDraft
                    currentDraft = draft
                    renderRecipeDraft(draft)
                }
                binding.btnApply.isEnabled = true
            }.onFailure { error ->
                binding.tvResult.text = getString(
                    R.string.ai_generation_failed,
                    error.localizedMessage ?: getString(R.string.unknown_error)
                )
                binding.btnApply.isEnabled = false
            }
            setBusy(false)
        }
    }

    private fun renderMealPlan(plan: AiMealPlan, recipes: List<Recipe>, local: MealPlan) {
        binding.tvResult.text = buildString {
            appendLine(plan.summary.ifBlank { getString(R.string.ai_plan_generated) })
            plan.meals.forEach { selection ->
                val recipe = recipes.firstOrNull { it.id == selection.recipeId }
                appendLine()
                appendLine("• ${recipe?.name.orEmpty()} · ${selection.servings} 人份")
                if (selection.reason.isNotBlank()) appendLine("  理由：${selection.reason}")
            }
            if (plan.notes.isNotBlank()) {
                appendLine()
                appendLine("提醒：${plan.notes}")
            }
            appendLine()
            appendLine(
                if (local.canCook) {
                    getString(R.string.ai_inventory_ready, local.allocations.size)
                } else {
                    getString(
                        R.string.ai_inventory_shortage,
                        local.shortages.joinToString("、") {
                            "${it.ingredientName}缺${(it.required - it.available).coerceAtLeast(1)}"
                        }
                    )
                }
            )
        }.trim()
    }

    private fun renderRecipeDraft(draft: AiRecipeDraft) {
        binding.tvResult.text = buildString {
            appendLine(draft.name)
            appendLine("${draft.baseServings} 人份")
            appendLine()
            appendLine("必需食材：${draft.requiredIngredients.joinToString("、")}")
            if (draft.optionalIngredients.isNotEmpty()) {
                appendLine("可选食材：${draft.optionalIngredients.joinToString("、")}")
            }
            appendLine()
            append(draft.steps)
            appendLine()
            appendLine()
            append(getString(R.string.ai_recipe_not_saved))
        }
    }

    private fun applyResult() {
        if (mode == Mode.MEAL_PLAN) applyMeal() else saveGeneratedRecipe()
    }

    private fun applyMeal() {
        val recipes = currentRecipes
        if (recipes.isEmpty()) return
        binding.btnApply.isEnabled = false
        setBusy(true)
        lifecycleScope.launch {
            runCatching { repository.cookRecipes(recipes) }
                .onSuccess { plan ->
                    if (plan.canCook) {
                        binding.tvResult.text = getString(
                            R.string.ai_cook_success,
                            plan.allocations.sumOf { it.amount }
                        )
                        Snackbar.make(binding.root, R.string.ai_cook_success_short, Snackbar.LENGTH_LONG)
                            .show()
                    } else {
                        repository.addShortagesToShopping(
                            recipes.joinToString("、") { it.name },
                            plan.shortages
                        )
                        binding.tvResult.text = buildString {
                            appendLine(getString(R.string.ai_not_cooked))
                            plan.shortages.forEach {
                                appendLine(
                                    "${it.ingredientName}：需要 ${it.required}，可用 ${it.available}"
                                )
                            }
                            append(getString(R.string.ai_shortages_added))
                        }
                        Snackbar.make(binding.root, R.string.ai_shortages_added_short, Snackbar.LENGTH_LONG)
                            .show()
                    }
                }
                .onFailure {
                    binding.btnApply.isEnabled = true
                    Snackbar.make(binding.root, R.string.ai_apply_failed, Snackbar.LENGTH_LONG)
                        .show()
                }
            setBusy(false)
        }
    }

    private fun saveGeneratedRecipe() {
        val draft = currentDraft ?: return
        val required = parseIngredients(draft.requiredIngredients, draft.name)
        val optional = parseIngredients(draft.optionalIngredients, draft.name)
        if (required.isEmpty()) {
            Snackbar.make(binding.root, R.string.ai_recipe_invalid, Snackbar.LENGTH_LONG).show()
            return
        }
        binding.btnApply.isEnabled = false
        lifecycleScope.launch {
            runCatching {
                database.recipeDao().insert(
                    CustomRecipeEntity(
                        name = draft.name,
                        requiredIngredientsData = RecipeIngredientCodec.encode(required),
                        optionalIngredientsData = RecipeIngredientCodec.encode(optional),
                        steps = draft.steps,
                        baseServings = draft.baseServings
                    )
                )
            }.onSuccess { id ->
                Snackbar.make(binding.root, R.string.ai_recipe_saved, Snackbar.LENGTH_LONG)
                    .setAction(R.string.view_details) {
                        startActivity(
                            Intent(this@AiAssistantActivity, RecipeDetailActivity::class.java)
                                .putExtra(
                                    RecipeDetailActivity.EXTRA_RECIPE_ID,
                                    RecipeCatalog.CUSTOM_ID_OFFSET + id.toInt()
                                )
                        )
                    }.show()
                currentDraft = null
            }.onFailure {
                binding.btnApply.isEnabled = true
                Snackbar.make(binding.root, R.string.ai_recipe_save_failed, Snackbar.LENGTH_LONG)
                    .show()
            }
        }
    }

    private fun parseIngredients(lines: List<String>, recipeName: String): List<IngredientRequirement> {
        var currentName = recipeName
        return lines.mapNotNull { raw ->
            val value = raw.trim()
            val normalized = value
                .replace("：", ":")
                .replace("x", "×")
                .replace("X", "×")
            val separator = if (normalized.contains(":")) ":" else "×"
            val parts = normalized.split(separator, limit = 2)
            val name = parts.getOrNull(0)?.trim().orEmpty()
            val amount = parts.getOrNull(1)
                ?.filter(Char::isDigit)
                ?.toIntOrNull()
                ?.coerceAtLeast(1)
                ?: 1
            if (name.isBlank()) null else IngredientRequirement(name, listOf(name), amount)
        }
    }

    private fun setBusy(busy: Boolean) {
        binding.progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        binding.btnGenerate.isEnabled = !busy
        binding.toggleMode.isEnabled = !busy
        if (busy) binding.btnApply.isEnabled = false
        binding.tvNetworkState.setText(
            if (busy) R.string.ai_loading else R.string.ai_network_ready
        )
    }

    private enum class Mode { MEAL_PLAN, RECIPE }
}
