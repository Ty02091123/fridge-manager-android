package com.fridge.fridgeapp.recipe

object RecipeIngredientCodec {
    fun encode(ingredients: List<IngredientRequirement>): String =
        ingredients.joinToString("\n") { ingredient ->
            listOf(
                ingredient.name,
                ingredient.aliases.joinToString(","),
                ingredient.amount.toString()
            ).joinToString("|")
        }

    fun decode(value: String): List<IngredientRequirement> =
        value.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                val name = parts.getOrNull(0)?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                val aliases = parts.getOrNull(1)
                    ?.split(",")
                    ?.map(String::trim)
                    ?.filter(String::isNotEmpty)
                    .orEmpty()
                    .ifEmpty { listOf(name) }
                val amount = parts.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                IngredientRequirement(name, aliases.distinct(), amount)
            }
            .toList()

    fun parseUserInput(text: String): List<IngredientRequirement> =
        text.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .mapNotNull { line ->
                val normalized = line.replace("：", ":")
                val match = Regex("""^(.+?)\s*[:：×xX]\s*(\d+)$""")
                    .matchEntire(normalized)
                    ?: return@mapNotNull null
                val name = match.groupValues[1].trim()
                val amount = match.groupValues[2].toIntOrNull()?.coerceAtLeast(1) ?: 1
                if (name.isBlank()) null else IngredientRequirement(name, listOf(name), amount)
            }
            .toList()
}
