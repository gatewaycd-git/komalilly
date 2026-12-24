// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.sqlite.SQLiteDataSource
import java.lang.reflect.Proxy
import java.sql.Connection
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Titles are compared without their capitals and accents, by the app and by its database ([plain]). */
class PlainTextTest {
    @get:Rule
    val folder = TemporaryFolder()

    private object Titles : Table("TITLES") {
        val title = text("title").nullable()
    }

    private val inPlain = Titles.title.plain()
    private val titles =
        listOf("Zot", "Élan", "elan 2", "Œuvre", "Ångström", "Łódź", "Straße", "ÇA", "Жук", "進撃の巨人", null)

    private fun database(): Database {
        val file = SQLiteDataSource().apply { url = "jdbc:sqlite:${folder.root.path}/titles.db" }
        return Database.connect(SturdyDataSource(file)).also { database ->
            transaction(database) {
                SchemaUtils.create(Titles)
                Titles.batchInsert(titles) { this[Titles.title] = it }
            }
        }
    }

    @AfterTest
    fun learnedAgain() {
        PlainText.isKnown = true
    }

    @Test
    fun capitalsAccentsAndStrokesDontCount() {
        assertEquals("elan", plain("Élan"))
        assertEquals("elan", plain("E\u0301LAN"), "the accent as a sign of its own")
        assertEquals("angstrom", plain("Ångström"))
        assertEquals("lodz", plain("Łódź"))
        assertEquals("жук", plain("Жук"))
        assertEquals("100% wolf_", plain("100% Wolf_"), "signs stay")
        assertEquals("", plain(""))
    }

    @Test
    fun theDatabaseHasItTheSameWay() {
        val said = transaction(database()) {
            Titles.select(Titles.title, inPlain).associate { it[Titles.title] to it[inPlain] }
        }

        assertEquals(titles.associateWith { title -> title?.let(::plain) }, said)
    }

    @Test
    fun aDatabaseThatCantLearnItStillListsEverything() {
        val kind = arrayOf(Connection::class.java)
        val notSqlite = Proxy.newProxyInstance(javaClass.classLoader, kind) { _, _, _ -> null } as Connection

        PlainText.teach(notSqlite)

        assertFalse(PlainText.isKnown)
        val ordered = transaction(database()) {
            Titles.selectAll().orderBy(Titles.title.plain()).map { it[Titles.title] }
        }
        assertEquals(titles.toSet(), ordered.toSet())
        assertEquals(listOf("elan 2", "Straße", "Zot"), ordered.filter { it in setOf("Zot", "elan 2", "Straße") })
    }
}
