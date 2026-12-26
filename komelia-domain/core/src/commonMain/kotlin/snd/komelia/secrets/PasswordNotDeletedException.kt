// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

/** The computer's password store kept what was to be forgotten: it may be back at the next start. */
class PasswordNotDeletedException : Exception("The password store wouldn't delete it")
