// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn
import kotlin.coroutines.resumeWithException

/** A stand-in for an interface of which a test uses little: [call] answers, null by default. */
inline fun <reified T> fake(crossinline call: (Method, Array<Any?>) -> Any? = { _, _ -> null }): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        call(method, args ?: emptyArray())
    } as T

/**
 * The answer of a suspending function of a [fake], from its [args]. An exception goes back through the caller's
 * continuation, as from a real suspending call: thrown out of the proxy, a checked one (an IOException) would reach
 * the caller wrapped in an UndeclaredThrowableException.
 */
@Suppress("UNCHECKED_CAST")
fun <R> suspending(args: Array<Any?>, block: suspend () -> R): Any? {
    val continuation = args.last() as Continuation<R>
    return try {
        block.startCoroutineUninterceptedOrReturn(continuation)
    } catch (e: Throwable) {
        continuation.resumeWithException(e)
        COROUTINE_SUSPENDED
    }
}
