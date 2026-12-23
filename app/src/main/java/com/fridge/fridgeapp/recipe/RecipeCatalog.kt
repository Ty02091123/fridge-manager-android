package com.fridge.fridgeapp.recipe

import com.fridge.fridgeapp.database.CustomRecipeEntity
import com.fridge.fridgeapp.database.FavoriteRecipeDao
import com.fridge.fridgeapp.database.RecipeDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

object RecipeCatalog {
    const val CUSTOM_ID_OFFSET = 1000

    fun toRecipe(entity: CustomRecipeEntity, favoriteKeys: Set<String>): Recipe =
        Recipe(
            id = CUSTOM_ID_OFFSET + entity.id,
            name = entity.name,
            requiredIngredients = RecipeIngredientCodec.decode(entity.requiredIngredientsData),
            optionalIngredients = RecipeIngredientCodec.decode(entity.optionalIngredientsData),
            steps = entity.steps,
            baseServings = entity.baseServings.coerceAtLeast(1),
            isCustom = true,
            isFavorite = ("custom:${CUSTOM_ID_OFFSET + entity.id}") in favoriteKeys
        )

    fun builtIns(favoriteKeys: Set<String>): List<Recipe> =
        RecipeRepository.builtInRecipes.map {
            it.copy(isFavorite = "builtin:${it.id}" in favoriteKeys)
        }

    suspend fun allOnce(recipeDao: RecipeDao, favoriteDao: FavoriteRecipeDao): List<Recipe> {
        val favoriteKeys = favoriteDao.getAllKeysOnce().toSet()
        val custom = recipeDao.getAllOnce().map { toRecipe(it, favoriteKeys) }
        return builtIns(favoriteKeys) + custom
    }

    suspend fun findById(
        recipeDao: RecipeDao,
        favoriteDao: FavoriteRecipeDao,
        id: Int
    ): Recipe? = allOnce(recipeDao, favoriteDao).firstOrNull { it.id == id }

    fun observe(
        recipeDao: RecipeDao,
        favoriteDao: FavoriteRecipeDao
    ): Flow<List<Recipe>> = combine(
        recipeDao.observeAll(),
        favoriteDao.observeAllKeys()
    ) { custom, favorites ->
        val favoriteKeys = favorites.toSet()
        builtIns(favoriteKeys) + custom.map { toRecipe(it, favoriteKeys) }
    }

    fun entityFor(
        id: Int,
        name: String,
        required: List<IngredientRequirement>,
        optional: List<IngredientRequirement>,
        steps: String,
        baseServings: Int
    ) = CustomRecipeEntity(
        id = (id - CUSTOM_ID_OFFSET).coerceAtLeast(0),
        name = name,
        requiredIngredientsData = RecipeIngredientCodec.encode(required),
        optionalIngredientsData = RecipeIngredientCodec.encode(optional),
        steps = steps,
        baseServings = baseServings.coerceAtLeast(1),
        updatedAt = System.currentTimeMillis()
    )
}
