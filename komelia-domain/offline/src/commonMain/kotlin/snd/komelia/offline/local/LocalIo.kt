// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.coroutines.CoroutineDispatcher

/** Where blocking file work on local library folders runs. */
expect val localIoDispatcher: CoroutineDispatcher
