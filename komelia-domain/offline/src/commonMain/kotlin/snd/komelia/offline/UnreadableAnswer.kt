// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import io.ktor.client.call.NoTransformationFoundException
import io.ktor.serialization.ContentConvertException
import kotlinx.serialization.SerializationException

/** Whether a server answered with something this app doesn't understand (and not an error, or nothing at all). */
fun isUnreadableAnswer(e: Throwable): Boolean =
    e is NoTransformationFoundException || e is SerializationException || e is ContentConvertException
