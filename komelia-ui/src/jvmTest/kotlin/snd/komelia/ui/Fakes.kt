// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn

/** A stand-in for an interface of which a test uses little: [call] answers, null by default. */
inline fun <reified T> fake(crossinline call: (Method, Array<Any?>) -> Any? = { _, _ -> null }): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        call(method, args ?: emptyArray())
    } as T

/** The answer of a suspending function of a [fake], from its [args]. */
@Suppress("UNCHECKED_CAST")
fun <R> suspending(args: Array<Any?>, block: suspend () -> R): Any? =
    block.startCoroutineUninterceptedOrReturn(args.last() as Continuation<R>)
