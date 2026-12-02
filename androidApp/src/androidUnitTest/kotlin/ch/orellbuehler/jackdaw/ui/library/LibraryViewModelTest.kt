package ch.orellbuehler.jackdaw.ui.library

import app.cash.turbine.test
import ch.orellbuehler.jackdaw.JackdawSdk
import ch.orellbuehler.jackdaw.MainDispatcherRule
import ch.orellbuehler.jackdaw.packSummary
import ch.orellbuehler.jackdaw.statsOf
import ch.orellbuehler.jackdaw.store.CramStatus
import ch.orellbuehler.jackdaw.store.CramTarget
import ch.orellbuehler.jackdaw.store.PackGroup
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun picksTheBusiestPackWithDueItems() {
        val packs =
            listOf(
                packSummary("a", due = 2, lastStudiedAt = 5),
                packSummary("b", due = 9, lastStudiedAt = 1),
                packSummary("c", due = 0, new = 30),
            )
        assertEquals("b", pickContinuePack(packs)?.id)
    }

    @Test
    fun breaksTiesByRecentStudy() {
        val packs = listOf(packSummary("a", due = 4, lastStudiedAt = 5), packSummary("b", due = 4, lastStudiedAt = 9))
        assertEquals("b", pickContinuePack(packs)?.id)
    }

    @Test
    fun fallsBackToPacksWithNewItems() {
        val packs = listOf(packSummary("a", new = 3, lastStudiedAt = 1), packSummary("b", new = 8, lastStudiedAt = 4))
        assertEquals("b", pickContinuePack(packs)?.id)
    }

    @Test
    fun hasNoTargetWhenEverythingIsDone() {
        assertNull(pickContinuePack(listOf(packSummary("a"))))
        assertNull(pickContinuePack(emptyList()))
    }

    @Test
    fun combinesPacksAndStats() =
        runTest {
            val sdk = mockk<JackdawSdk>()
            val packs = MutableStateFlow(listOf(packSummary("a", due = 3)))
            every { sdk.observePacks() } returns packs
            every { sdk.observeStats(7) } returns flowOf(statsOf(streak = 4, reviewsToday = 5))
            every { sdk.samplePacks() } returns emptyList()
            every { sdk.observeGroups() } returns flowOf(emptyList())
            val viewModel = LibraryViewModel(sdk)
            viewModel.state.test {
                var state = awaitItem()
                while (!state.loaded) state = awaitItem()
                assertEquals(4, state.stats?.currentStreak)
                assertEquals(3, state.totalDue)
                assertEquals("a", state.continuePack?.id)
                assertFalse(state.packs.isEmpty())
                packs.value = emptyList()
                state = awaitItem()
                assertTrue(state.packs.isEmpty())
                assertNull(state.continuePack)
            }
        }

    @Test
    fun filtersByGroupAndKeepsArchivedPacksApart() {
        val packs =
            listOf(
                packSummary("a", due = 2, groupIds = listOf("g1")),
                packSummary("b", due = 5),
                packSummary("c", due = 9, archived = true, groupIds = listOf("g1")),
            )
        val groups = listOf(PackGroup("g1", "Favourites", listOf("a", "c")))
        val state = LibraryState(loaded = true, packs = packs, groups = groups)
        assertEquals(listOf("a", "b"), state.visible.map { it.id })
        assertEquals(7, state.totalDue)
        assertEquals("b", state.continuePack?.id)
        assertEquals(listOf("a"), state.copy(selected = LibraryFilter.Group("g1")).visible.map { it.id })
        assertEquals(listOf("c"), state.copy(selected = LibraryFilter.Archived).visible.map { it.id })
        assertEquals(LibraryFilter.All, state.copy(selected = LibraryFilter.Group("gone")).filter)
        assertEquals(LibraryFilter.All, state.copy(packs = packs.take(2), selected = LibraryFilter.Archived).filter)
        assertEquals(LibraryFilter.Archived, state.copy(packs = packs.drop(2)).filter)
    }

    @Test
    fun offersCramOnlyForAGroupWithStudiablePacks() {
        val groups = listOf(PackGroup("g1", "Exam", listOf("a")), PackGroup("g2", "Old", listOf("c")))
        val packs =
            listOf(
                packSummary("a", groupIds = listOf("g1")),
                packSummary("c", archived = true, groupIds = listOf("g2")),
                packSummary("b"),
            )
        val state = LibraryState(loaded = true, packs = packs, groups = groups)
        assertNull(state.cramGroupId)
        assertEquals("g1", state.copy(selected = LibraryFilter.Group("g1")).cramGroupId)
        assertNull(state.copy(selected = LibraryFilter.Group("g2")).cramGroupId)
        assertNull(state.copy(selected = LibraryFilter.Group("gone")).cramGroupId)
        assertNull(state.copy(selected = LibraryFilter.Archived).cramGroupId)
    }

    @Test
    fun observesAndControlsTheCramOfTheSelectedGroup() =
        runTest {
            val sdk = mockk<JackdawSdk>(relaxed = true)
            val status = CramStatus(true, 40, 10, 1, 1, null, null, null, 0)
            every { sdk.observePacks() } returns flowOf(listOf(packSummary("a", groupIds = listOf("g1"))))
            every { sdk.observeStats(7) } returns flowOf(statsOf())
            every { sdk.samplePacks() } returns emptyList()
            every { sdk.observeGroups() } returns flowOf(listOf(PackGroup("g1", "Exam", listOf("a"))))
            every { sdk.observeCram(CramTarget.group("g1")) } returns flowOf(status)
            val viewModel = LibraryViewModel(sdk)
            viewModel.cram.test {
                assertNull(awaitItem())
                viewModel.state.test {
                    var state = awaitItem()
                    while (!state.loaded) state = awaitItem()
                    viewModel.select(LibraryFilter.Group("g1"))
                    while (state.cramGroupId == null) state = awaitItem()
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(status, awaitItem())
                var restarted: String? = null
                viewModel.setCramExamDate("2027-01-20")
                viewModel.restartCram { restarted = it }
                viewModel.endCram()
                coVerify { sdk.setCramExamDate(CramTarget.group("g1"), "2027-01-20") }
                coVerify { sdk.restartCram(CramTarget.group("g1")) }
                coVerify { sdk.endCram(CramTarget.group("g1")) }
                assertEquals("g1", restarted)
            }
        }
}
