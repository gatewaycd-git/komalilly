// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.about

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Keeps Settings > Advanced > Open-source licenses complete: the files it names exist, and every generated library
 * has a licence whose text names its real copyright holders (a new MIT or BSD dependency needs its own licence
 * file in licenses/, listed under licenseFiles in notices.json).
 */
class OpenSourceLicensesTest {
    private val files = File("src/commonMain/composeResources/files")
    private val notices = Json.parseToJsonElement(File(files, "licenses/notices.json").readText()).jsonObject

    @Test
    fun `every licence file the hand-kept list names exists`() {
        for (group in listOf("native", "sourceIncluded", "epubReaders", "fonts")) {
            for (entry in notices.getValue(group).jsonArray) {
                val file = entry.jsonObject.getValue("file").jsonPrimitive.content
                assertTrue(File(files, "licenses/$file").isFile, "$group: licenses/$file is missing")
            }
        }
        for ((prefix, file) in notices.getValue("licenseFiles").jsonObject) {
            assertTrue(File(files, "licenses/${file.jsonPrimitive.content}").isFile, "$prefix: $file is missing")
        }
    }

    @Test
    fun `every Android and desktop library has a licence with its real copyright line`() {
        val ownFiles = notices.getValue("licenseFiles").jsonObject.keys
        for (name in listOf("aboutlibraries.json", "aboutlibraries-desktop.json")) {
            val definitions = Json.parseToJsonElement(File(files, name).readText()).jsonObject
            val licenses = definitions.getValue("licenses").jsonObject
            val libraries = definitions.getValue("libraries").jsonArray.map { it.jsonObject }
            assertTrue(libraries.size > 100, "$name lists only ${libraries.size} libraries")
            for (library in libraries) {
                val id = library.getValue("uniqueId").jsonPrimitive.content
                val ids = library["licenses"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
                if (ids.isEmpty()) fail("$name: $id has no licence")
                val hasOwnFile = ownFiles.any { id.startsWith(it) }
                for (licenseId in ids) {
                    val text = (licenses[licenseId] as? JsonObject)?.get("content")?.jsonPrimitive?.content
                    val template = text == null || "<year>" in text || "<<var" in text || "<owner>" in text
                    if (template && !hasOwnFile) {
                        fail("$name: $id ($licenseId) has only a template licence text; add its own licence file")
                    }
                }
            }
        }
    }
}
