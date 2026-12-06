// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** When pages rebuild their data: the data source switching, or a server signed in to or out of. */
@OptIn(ExperimentalCoroutinesApi::class)
class DataSourceGenerationsTest {
    private val api = MutableStateFlow<Any>("server api")
    private val signedIn = MutableStateFlow<Set<String>?>(null)

    private fun counted(block: () -> Unit): List<Int> = buildList {
        runTest(UnconfinedTestDispatcher()) {
            val collecting = launch { dataSourceGenerations(api, signedIn).collect { add(it) } }
            block()
            collecting.cancel()
        }
    }

    @Test
    fun `start-up counts once, after the saved servers are read`() {
        assertEquals(listOf(0), counted { signedIn.value = setOf("heather", "mint") })
    }

    @Test
    fun `signing out of a server and in again each count`() {
        val seen = counted {
            signedIn.value = setOf("heather", "mint")
            signedIn.value = setOf("heather")
            signedIn.value = setOf("heather", "mint")
        }
        assertEquals(listOf(0, 1, 2), seen)
    }

    @Test
    fun `the same servers read again (a new name, a new order) don't count`() {
        val seen = counted {
            signedIn.value = setOf("heather", "mint")
            signedIn.value = setOf("mint", "heather")
        }
        assertEquals(listOf(0), seen)
    }

    @Test
    fun `the data source switching still counts`() {
        val seen = counted {
            signedIn.value = setOf("heather")
            api.value = "offline api"
        }
        assertEquals(listOf(0, 1), seen)
    }
}
