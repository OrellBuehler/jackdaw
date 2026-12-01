package ch.orellbuehler.jackdaw.store

import ch.orellbuehler.jackdaw.FakeClock
import ch.orellbuehler.jackdaw.JackdawSdk
import ch.orellbuehler.jackdaw.card
import ch.orellbuehler.jackdaw.packJson
import ch.orellbuehler.jackdaw.study.Grade
import ch.orellbuehler.jackdaw.study.SessionConfig
import ch.orellbuehler.jackdaw.study.SessionMode
import ch.orellbuehler.jackdaw.study.SessionState
import ch.orellbuehler.jackdaw.study.StudySession
import ch.orellbuehler.jackdaw.sync.newTestDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val PACK = "test.pack"
private const val FLIP = """{"exercises":{"card":["flip"]}}"""

class CramTest {
    private val clock = FakeClock()
    private val driver = newTestDriver()
    private val sdk = JackdawSdk(driver, clock, { TimeZone.UTC }, Random(1), Dispatchers.Unconfined)
    private val target = CramTarget.pack(PACK)

    private fun source(
        id: String = PACK,
        cards: Int = 5,
        reversible: Boolean = false,
    ): String =
        packJson(
            *(1..cards).map { card("c$it", "front $it", "back $it") }.toTypedArray(),
            study = """{"exercises":{"card":["flip"]},"reversible":$reversible}""",
        ).replace(PACK, id)

    private suspend fun import(
        id: String = PACK,
        cards: Int = 5,
        reversible: Boolean = false,
    ) = assertIs<ImportResult.Success>(sdk.importPack(source(id, cards, reversible)))

    private suspend fun status(t: CramTarget = target) = sdk.observeCram(t).first()

    private suspend fun play(
        session: StudySession,
        wrongFirst: Set<Int> = emptySet(),
        stopAfter: Int = Int.MAX_VALUE,
    ) {
        var answered = 0
        var retry = false
        while (answered < stopAfter) {
            when (val state = session.state.value) {
                is SessionState.Question -> {
                    retry = state.isRetry
                    session.reveal()
                }
                is SessionState.Feedback -> {
                    val grade = if (retry || answered + 1 !in wrongFirst) Grade.GOOD else Grade.AGAIN
                    session.selfGrade(grade)
                    if (!retry) answered++
                }
                is SessionState.Finished -> return
            }
        }
        session.finish()
    }

    private fun today() = Instant.fromEpochMilliseconds(clock.millis).toLocalDateTime(TimeZone.UTC).date

    private fun inDays(days: Int) = today().plus(days, DateTimeUnit.DAY).toString()

    @Test
    fun noRunUntilARoundStartsAndPreviewsDoNotWrite() =
        runTest {
            import()
            assertEquals(CramStatus(false, 5, 0, 0, 0L, null, null, null, 0), status())
            assertEquals(5, sdk.previewSession(PACK, SessionConfig.cram()).totalCount)
            assertFalse(status().active)
            sdk.startSession(PACK, SessionConfig.cram())
            val started = status()
            assertTrue(started.active)
            assertEquals(clock.millis, started.startedAt)
            assertEquals(5, started.total)
        }

    @Test
    fun progressFollowsTheLogAndAWrongFirstAttemptStaysOpen() =
        runTest {
            import()
            val session = sdk.startSession(PACK, SessionConfig.cram().withSize(3))
            assertEquals(SessionMode.CRAM, session.mode)
            play(session, wrongFirst = setOf(2))
            val afterRound = status()
            assertEquals(2, afterRound.done)
            assertEquals(1, afterRound.missed)
            assertEquals(5, afterRound.total)
            val next = sdk.startSession(PACK, SessionConfig.cram().withSize(10))
            assertEquals(3, sdk.previewSession(PACK, SessionConfig.cram().withSize(10)).totalCount)
            play(next)
            assertEquals(CramStatus(true, 5, 5, 0, afterRound.startedAt, null, null, null, 5), status())
            assertEquals(0, sdk.previewSession(PACK, SessionConfig.cram()).totalCount)
        }

    @Test
    fun anAbandonedRoundResumesWhereItStoppedAcrossRestarts() =
        runTest {
            import()
            play(sdk.startSession(PACK, SessionConfig.cram()), stopAfter = 2)
            assertEquals(2, status().done)
            val again = JackdawSdk(driver, clock, { TimeZone.UTC }, Random(1), Dispatchers.Unconfined)
            assertEquals(2, again.observeCram(target).first().done)
            assertEquals(3, again.previewSession(PACK, SessionConfig.cram()).totalCount)
        }

    @Test
    fun learnAnswersGivenDuringTheRunCountButEarlierOnesDoNot() =
        runTest {
            import()
            play(sdk.startSession(PACK, SessionConfig.learn().withNewLimit(2)))
            clock.advanceMinutes(1)
            sdk.startSession(PACK, SessionConfig.cram())
            assertEquals(0, status().done)
            clock.advanceMinutes(1)
            play(sdk.startSession(PACK, SessionConfig.learn().withNewLimit(2)))
            assertEquals(2, status().done)
            clock.advanceMinutes(1)
            play(sdk.startSession(PACK, SessionConfig.practice().withSize(1)))
            assertTrue(status().done >= 2)
        }

    @Test
    fun cramDoesNotMoveTheSchedule() =
        runTest {
            import()
            play(sdk.startSession(PACK, SessionConfig.cram()))
            val pack = sdk.observePacks().first().single()
            assertEquals(5, pack.newCount)
            assertEquals(0, sdk.observeStats().first().facetsLearned)
            assertEquals(5, sdk.observeStats().first().reviewsToday)
        }

    @Test
    fun restartClearsProgressAndKeepsTheExamDate() =
        runTest {
            import()
            val exam = inDays(5)
            sdk.setCramExamDate(target, exam)
            play(sdk.startSession(PACK, SessionConfig.cram()), wrongFirst = setOf(1))
            assertEquals(4, status().done)
            clock.advanceMinutes(10)
            sdk.restartCram(target)
            val restarted = status()
            assertTrue(restarted.active)
            assertEquals(0, restarted.done)
            assertEquals(0, restarted.missed)
            assertEquals(clock.millis, restarted.startedAt)
            assertEquals(exam, restarted.examDate)
            assertEquals(5, sdk.previewSession(PACK, SessionConfig.cram()).totalCount)
        }

    @Test
    fun endingARunForgetsItAndTheNextRoundStartsANewOne() =
        runTest {
            import()
            sdk.setCramExamDate(target, inDays(3))
            play(sdk.startSession(PACK, SessionConfig.cram()), stopAfter = 1)
            sdk.endCram(target)
            assertEquals(CramStatus(false, 5, 0, 0, 0L, null, null, null, 0), status())
            clock.advanceMinutes(5)
            sdk.startSession(PACK, SessionConfig.cram())
            val fresh = status()
            assertEquals(0, fresh.done)
            assertNull(fresh.examDate)
        }

    @Test
    fun reversibleCardsCountBothDirections() =
        runTest {
            import(cards = 3, reversible = true)
            assertEquals(6, status().total)
            play(sdk.startSession(PACK, SessionConfig.cram()))
            assertEquals(3, status().done)
            play(sdk.startSession(PACK, SessionConfig.cram()))
            assertEquals(6, status().done)
        }

    @Test
    fun examDatesAreValidatedAndStartARunWhenThereIsNone() =
        runTest {
            import()
            sdk.setCramExamDate(target, "soon")
            sdk.setCramExamDate(target, "2026-13-40")
            sdk.setCramExamDate(target, null)
            assertFalse(status().active)
            sdk.setCramExamDate(CramTarget.pack("missing"), inDays(2))
            assertFalse(status(CramTarget.pack("missing")).active)
            sdk.setCramExamDate(target, inDays(2))
            val started = status()
            assertTrue(started.active)
            assertEquals(inDays(2), started.examDate)
            sdk.setCramExamDate(target, "not a date")
            assertEquals(inDays(2), status().examDate)
            sdk.setCramExamDate(target, null)
            assertNull(status().examDate)
            assertNull(status().quotaToday)
            assertTrue(status().active)
        }

    @Test
    fun theExamQuotaSpreadsTheOpenFacetsOverTheDaysLeft() =
        runTest {
            import(cards = 12)
            sdk.setCramExamDate(target, inDays(4))
            var day = status()
            assertEquals(4, day.daysLeft)
            assertEquals(3, day.quotaToday)
            assertEquals(0, day.doneToday)

            play(sdk.startSession(PACK, SessionConfig.cram().withSize(3)))
            day = status()
            assertEquals(3, day.quotaToday, "the quota does not shrink while it is being worked off")
            assertEquals(3, day.doneToday)

            clock.advanceDays(1)
            day = status()
            assertEquals(3, day.daysLeft)
            assertEquals(3, day.quotaToday)
            assertEquals(0, day.doneToday)
            play(sdk.startSession(PACK, SessionConfig.cram().withSize(4)))
            day = status()
            assertEquals(4, day.doneToday)
            assertEquals(7, day.done)
            assertEquals(3, day.quotaToday)

            clock.advanceDays(1)
            day = status()
            assertEquals(2, day.daysLeft)
            assertEquals(3, day.quotaToday)
            assertEquals(0, day.doneToday)
            play(sdk.startSession(PACK, SessionConfig.cram().withSize(3)))

            clock.advanceDays(1)
            day = status()
            assertEquals(1, day.daysLeft)
            assertEquals(2, day.quotaToday)

            clock.advanceDays(1)
            day = status()
            assertEquals(1, day.daysLeft, "the exam day itself still has one day left")
            assertEquals(2, day.quotaToday)
            assertEquals(inDays(0), day.examDate)

            clock.advanceDays(1)
            day = status()
            assertNull(day.daysLeft)
            assertNull(day.quotaToday)
            assertNotNull(day.examDate)
            assertEquals(10, day.done)
        }

    @Test
    fun aRunWithoutAnExamDateHasNoQuota() =
        runTest {
            import()
            sdk.startSession(PACK, SessionConfig.cram())
            val run = status()
            assertNull(run.examDate)
            assertNull(run.daysLeft)
            assertNull(run.quotaToday)
        }

    @Test
    fun daysFollowTheDeviceTimeZone() =
        runTest {
            val zurichClock = FakeClock(Instant.parse("2023-11-14T22:30:00Z").toEpochMilliseconds())
            val zurich = JackdawSdk(newTestDriver(), zurichClock, { TimeZone.of("Europe/Zurich") }, Random(1), Dispatchers.Unconfined)
            assertIs<ImportResult.Success>(zurich.importPack(source(cards = 4)))
            zurich.setCramExamDate(target, "2023-11-16")
            play(zurich.startSession(PACK, SessionConfig.cram().withSize(1)))
            var run = zurich.observeCram(target).first()
            assertEquals(1, run.doneToday)
            assertEquals(2, run.daysLeft)
            assertEquals(2, run.quotaToday)
            zurichClock.advanceMinutes(60)
            run = zurich.observeCram(target).first()
            assertEquals(0, run.doneToday)
            assertEquals(1, run.daysLeft)
            assertEquals(3, run.quotaToday)
        }

    @Test
    fun aGroupCramSpansItsNonArchivedPacksAndRecordsToEachPack() =
        runTest {
            import("a", 3)
            import("b", 2)
            import("c", 4)
            val group = assertNotNull(sdk.createGroup("Exam"))
            for (id in listOf("a", "b", "c")) sdk.setPackInGroup(id, group, true)
            sdk.setPackArchived("c", true)
            val groupTarget = CramTarget.group(group)
            assertTrue(groupTarget.isGroup)
            assertEquals(5, status(groupTarget).total)
            assertFalse(status(groupTarget).active)

            val session = sdk.startGroupCram(group)
            assertEquals(group, session.packId)
            assertEquals(SessionMode.CRAM, session.mode)
            assertTrue(status(groupTarget).active)
            play(session)
            val done = status(groupTarget)
            assertEquals(5, done.done)
            assertEquals(5, done.doneToday)
            val packs = sdk.observePacks().first().associateBy { it.id }
            assertTrue(packs.getValue("a").lastStudiedAt > 0)
            assertTrue(packs.getValue("b").lastStudiedAt > 0)
            assertEquals(0, packs.getValue("c").lastStudiedAt)
            assertFalse(status(CramTarget.pack("a")).active)
            assertEquals(0, sdk.startGroupCram(group).let { it.state.value as? SessionState.Question }?.total ?: 0)
        }

    @Test
    fun aGroupRoundMixesPacksByStrength() =
        runTest {
            import("a", 2)
            import("b", 2)
            val group = assertNotNull(sdk.createGroup("Exam"))
            sdk.setPackInGroup("a", group, true)
            sdk.setPackInGroup("b", group, true)
            val session = sdk.startGroupCram(group)
            assertEquals(4, assertIs<SessionState.Question>(session.state.value).total)
            sdk.setCramExamDate(CramTarget.group("missing"), inDays(3))
            assertFalse(status(CramTarget.group("missing")).active)
        }

    @Test
    fun runsAreRemovedWithTheirPackResetOrGroup() =
        runTest {
            import()
            sdk.startSession(PACK, SessionConfig.cram())
            sdk.resetProgress(PACK)
            assertFalse(status().active)

            sdk.startSession(PACK, SessionConfig.cram())
            assertTrue(status().active)
            sdk.deletePack(PACK)
            import()
            assertFalse(status().active)

            val group = assertNotNull(sdk.createGroup("Exam"))
            sdk.setPackInGroup(PACK, group, true)
            sdk.startGroupCram(group)
            assertTrue(status(CramTarget.group(group)).active)
            sdk.deleteGroup(group)
            assertFalse(status(CramTarget.group(group)).active)
        }

    @Test
    fun targetsCompareByKindAndId() {
        assertEquals(CramTarget.pack("x"), CramTarget.pack("x"))
        assertFalse(CramTarget.pack("x") == CramTarget.group("x"))
        assertEquals("x", CramTarget.group("x").id)
    }
}
