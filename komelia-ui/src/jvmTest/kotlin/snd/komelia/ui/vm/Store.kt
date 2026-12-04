// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Proxy
import java.lang.reflect.WildcardType

/**
 * An in-memory stand-in for a settings interface such as CommonSettingsRepository: `getX()` is a flow of what
 * `putX(value)` stored last, starting from [initial]["X"] or a plain default for its type (false, 0, "", empty, the
 * first value of an enum, else null). [puts] records every put, in order.
 */
class Store<T : Any>(
    type: Class<T>,
    private val initial: Map<String, Any?> = emptyMap(),
    /** Answers for its other functions, by name (a suspending one returns its result as it is). */
    private val answers: Map<String, (Array<Any?>) -> Any?> = emptyMap(),
) {
    private val values = mutableMapOf<String, MutableStateFlow<Any?>>()
    val puts = mutableListOf<Pair<String, Any?>>()

    @Suppress("UNCHECKED_CAST")
    val repo: T = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
        // a function taking a value class has a suffix on its name: putUserId-abc12
        val name = method.name.substringBefore('-')
        when {
            name == "toString" -> "Store(${type.simpleName})"
            name == "hashCode" -> System.identityHashCode(proxy)
            name == "equals" -> proxy === args?.firstOrNull()
            name in answers -> answers.getValue(name)(args ?: emptyArray())
            name.startsWith("get") && Flow::class.java.isAssignableFrom(method.returnType) ->
                flow(name.removePrefix("get"), method.genericReturnType)

            name.startsWith("put") -> {
                val key = name.removePrefix("put")
                val value = args!!.first()
                puts += key to value
                values.getOrPut(key) { MutableStateFlow(value) }.value = value
                Unit
            }

            else -> error("Store has no answer for ${type.simpleName}.$name")
        }
    } as T

    /** The value stored under [key] now (as `getKey()` would give it). */
    @Suppress("UNCHECKED_CAST")
    fun <V> value(key: String): V = (if (key in values) values.getValue(key).value else initial[key]) as V

    private fun flow(key: String, type: java.lang.reflect.Type) = values.getOrPut(key) {
        MutableStateFlow(if (key in initial) initial[key] else defaultFor(type))
    }

    private fun defaultFor(flowType: java.lang.reflect.Type): Any? {
        var arg = (flowType as? ParameterizedType)?.actualTypeArguments?.firstOrNull()
        if (arg is WildcardType) arg = arg.upperBounds.first()
        val raw = when (arg) {
            is ParameterizedType -> arg.rawType as Class<*>
            is Class<*> -> arg
            else -> return null
        }
        return when {
            raw == java.lang.Boolean::class.java -> false
            raw == java.lang.Integer::class.java -> 0
            raw == java.lang.Long::class.java -> 0L
            raw == java.lang.Float::class.java -> 0f
            raw == java.lang.Double::class.java -> 0.0
            raw == String::class.java -> ""
            List::class.java.isAssignableFrom(raw) -> emptyList<Any>()
            Set::class.java.isAssignableFrom(raw) -> emptySet<Any>()
            Map::class.java.isAssignableFrom(raw) -> emptyMap<Any, Any>()
            raw.isEnum -> raw.enumConstants.first()
            else -> null
        }
    }

    companion object {
        inline operator fun <reified T : Any> invoke(
            initial: Map<String, Any?> = emptyMap(),
            answers: Map<String, (Array<Any?>) -> Any?> = emptyMap(),
        ) = Store(T::class.java, initial, answers)
    }
}
