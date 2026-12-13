// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.opened

/** Why a file another app gave can't be had. What is wrong inside a book's file its own page says. */
enum class IncomingTrouble { GONE, NO_ACCESS, NO_SPACE, NOT_A_BOOK, CANT_READ }

class IncomingFileException(val trouble: IncomingTrouble, cause: Throwable? = null) :
    Exception("The file can't be opened: $trouble", cause)

/** The file another app asks to have opened. */
interface FileToOpen {
    /** Throws [IncomingFileException]. Can take a while: the other app may have to fetch the file first. */
    suspend fun read(): IncomingFile

    /** The reader was left: back to the other app. */
    fun close()
}
