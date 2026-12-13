package ch.orellbuehler.jackdaw

import ch.orellbuehler.jackdaw.store.ImportResult
import ch.orellbuehler.jackdaw.study.FlipExercise
import ch.orellbuehler.jackdaw.study.SessionConfig
import ch.orellbuehler.jackdaw.study.SessionState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SdkLargePackTest {
    private val fixture = SdkFixture(driver = CursorWindowDriver())
    private val sdk get() = fixture.sdk

    private fun card(
        id: String,
        front: String,
    ) = """{"id":"$id","type":"card","front":"$front","back":"back $id"}"""

    private fun pack(
        items: List<String>,
        details: String = "",
    ) = """{"format":"jackdaw-pack","version":1,"id":"large","title":"Large",$details
        "study":{"exercises":{"card":["flip"]},"newPerSession":50},"items":[${items.joinToString(",")}]}"""

    @Test
    fun aPackLargerThanTheCursorWindowCanBeExportedAndEdited() =
        runTest {
            val text = "€ä😀".repeat(40_000)
            val json = pack((1..10).map { card("c$it", text) })
            assertTrue(json.encodeToByteArray().size > 3_000_000)
            fixture.importOk(json)
            assertEquals(json, sdk.exportPack("large"))
            assertTrue(text in assertNotNull(sdk.itemSource("large", "c3")))
            assertIs<ImportResult.Success>(sdk.deleteItem("large", "c3"))
            assertEquals((1..10).filter { it != 3 }.map { "c$it" }, sdk.items("large").map { it.id })
            assertFalse("\"c3\"" in assertNotNull(sdk.exportPack("large")))
            assertEquals(9, fixture.studyFlipCards("large").total)
        }

    @Test
    fun anItemLargerThanTheCursorWindowCanBeStudied() =
        runTest {
            val text = "€ä😀".repeat(300_000)
            val json = pack(listOf(card("huge", text), card("small", "front")))
            fixture.importOk(json)
            assertEquals(2, assertNotNull(sdk.observePack("large").first()).summary.itemCount)
            val session = sdk.startSession("large", SessionConfig.learn())
            val exercise = assertIs<FlipExercise>(assertIs<SessionState.Question>(session.state.value).exercise)
            assertEquals("huge", exercise.itemId)
            assertEquals(text, exercise.prompt.plain)
            assertEquals(2, fixture.studyFlipCards("large").total)
            assertEquals(json, sdk.exportPack("large"))
            sdk.deletePack("large")
            assertEquals(emptyList(), sdk.observePacks().first())
        }

    @Test
    fun overlongPackDetailsAreShortenedInTheLibrary() =
        runTest {
            val long = "ä".repeat(1_100_000)
            val tags = (1..10_000).joinToString(",") { "\"tag $it ${"t".repeat(300)}\"" }
            val details =
                """"description":"$long","author":"a${"😀".repeat(600_000)}","license":"$long","tags":[$tags],
                "sections":[{"id":"s","title":"$long","description":"$long"}],"""
            val json = pack(listOf(card("c1", "front")), details).replace("\"title\":\"Large\"", "\"title\":\"$long\"")
            fixture.importOk(json)
            val summary = sdk.observePacks().first().single()
            assertEquals(long.take(20_000), summary.title)
            assertEquals(long.take(20_000), summary.descriptionText)
            val detail = assertNotNull(sdk.observePack("large").first())
            assertEquals("a" + "😀".repeat(9_999), detail.author)
            assertEquals(long.take(20_000), detail.license)
            assertEquals(200, detail.tags.size)
            assertEquals("tag 1 " + "t".repeat(194), detail.tags.first())
            assertEquals(long.take(20_000), detail.sections.first().title)
            assertEquals(long.take(20_000), detail.sections.first().descriptionText)
            assertEquals(json, sdk.exportPack("large"))
            assertEquals(1, fixture.studyFlipCards("large").total)
        }
}
