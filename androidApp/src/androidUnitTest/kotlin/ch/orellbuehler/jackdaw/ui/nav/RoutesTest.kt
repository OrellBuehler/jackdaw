package ch.orellbuehler.jackdaw.ui.nav

import ch.orellbuehler.jackdaw.study.PracticeFilter
import ch.orellbuehler.jackdaw.study.SessionMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class RoutesTest {
    @Test
    fun learnRouteMapsToTheWholePack() {
        val config = StudyRoute("p").toConfig()
        assertEquals(SessionMode.LEARN, config.mode)
        assertNull(config.sectionId)
        assertEquals(0, config.size)
        assertEquals(-1, config.newLimit)
        assertEquals(PracticeFilter.ALL, config.filter)
    }

    @Test
    fun practiceRouteCarriesSectionAndFilter() {
        val config = StudyRoute("p", SessionMode.PRACTICE.name, "chapter-1", PracticeFilter.QUIZ.name).toConfig()
        assertEquals(SessionMode.PRACTICE, config.mode)
        assertEquals("chapter-1", config.sectionId)
        assertEquals(PracticeFilter.QUIZ, config.filter)
    }

    @Test
    fun unknownValuesFallBackToDefaults() {
        val config = StudyRoute("p", "NOPE", null, "NOPE").toConfig()
        assertEquals(SessionMode.LEARN, config.mode)
        assertEquals(PracticeFilter.ALL, config.filter)
    }

    @Test
    fun ungroupedSectionIsDistinctFromTheWholePack() {
        assertEquals("", StudyRoute("p", sectionId = "").toConfig().sectionId)
    }

    @Test
    fun cramRouteMapsToACramConfig() {
        val config = StudyRoute("p", SessionMode.CRAM.name, "chapter-1").toConfig()
        assertEquals(SessionMode.CRAM, config.mode)
        assertEquals("chapter-1", config.sectionId)
        assertEquals(0, config.size)
        assertFalse(config.rescheduleInPractice)
    }

    @Test
    fun groupCramCarriesTheGroupId() {
        val route = StudyRoute("g", SessionMode.CRAM.name, groupId = "g")
        assertEquals("g", route.groupId)
        assertEquals(SessionMode.CRAM, route.toConfig().mode)
        assertNull(StudyRoute("p").groupId)
    }
}
