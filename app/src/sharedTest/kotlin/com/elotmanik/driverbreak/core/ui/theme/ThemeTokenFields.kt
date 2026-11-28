package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import java.lang.reflect.Modifier

/**
 * Reads the tokens of a token object (such as [LightTokens]) by reflection, so a token added in
 * Color.kt without its resource, or the other way round, fails the tests. Compose's [Color] is a
 * value class stored as a long, and [Dp] as a float.
 */
internal object ThemeTokenFields {
    fun colors(tokens: Any): Map<String, Color> = fields(tokens, Long::class.javaPrimitiveType)
        .mapValues { (_, value) -> Color((value as Long).toULong()) }

    fun dps(tokens: Any): Map<String, Dp> = fields(tokens, Float::class.javaPrimitiveType)
        .mapValues { (_, value) -> Dp(value as Float) }

    /** `AcceptRingWidth` becomes `accept_ring_width`, the resource name after its prefix. */
    fun resourceName(field: String): String =
        field.replace(Regex("(?<!^)([A-Z])"), "_$1").lowercase()

    private fun fields(tokens: Any, type: Class<*>?): Map<String, Any> =
        tokens.javaClass.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == type }
            .associate { field ->
                field.isAccessible = true
                field.name to field.get(null)
            }
}
