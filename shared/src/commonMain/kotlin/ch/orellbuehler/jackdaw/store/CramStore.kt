package ch.orellbuehler.jackdaw.store

import ch.orellbuehler.jackdaw.db.JackdawDatabase
import ch.orellbuehler.jackdaw.study.CramFacet
import ch.orellbuehler.jackdaw.study.CramProgress
import ch.orellbuehler.jackdaw.study.Facet
import ch.orellbuehler.jackdaw.study.LoadedPack
import kotlinx.datetime.LocalDate

internal class CramStore(
    private val db: JackdawDatabase,
    private val env: Env,
    private val packs: PackStore,
) {
    private val library get() = db.libraryQueries
    private val reviews get() = db.reviewQueries

    fun exists(target: CramTarget): Boolean =
        if (target.isGroup) {
            library.selectGroups().executeAsList().any { it.id == target.id }
        } else {
            db.packQueries.selectPack(target.id).executeAsOneOrNull() != null
        }

    fun ensureRun(target: CramTarget) {
        if (library.selectCramRun(target.scope).executeAsOneOrNull() != null || !exists(target)) return
        library.insertCramRun(target.scope, env.now(), null)
        env.changed()
    }

    fun restart(target: CramTarget) {
        if (!exists(target)) return
        val now = env.now()
        db.transaction {
            library.insertCramRun(target.scope, now, null)
            library.setCramStart(now, target.scope)
        }
        env.changed()
    }

    fun end(target: CramTarget) {
        library.deleteCramRun(target.scope)
        env.changed()
    }

    fun setExamDate(
        target: CramTarget,
        isoDate: String?,
    ) {
        val day = isoDate?.let { parse(it) ?: return }
        db.transaction {
            if (library.selectCramRun(target.scope).executeAsOneOrNull() == null) {
                if (day == null || !exists(target)) return@transaction
                library.insertCramRun(target.scope, env.now(), day.toLong())
            } else {
                library.setCramExamDay(day?.toLong(), target.scope)
            }
        }
        env.changed()
    }

    fun packsOf(target: CramTarget): List<LoadedPack> = memberIds(target).mapNotNull { packs.load(it) }

    fun progress(
        target: CramTarget,
        packIds: List<String>,
    ): CramProgress {
        val run = library.selectCramRun(target.scope).executeAsOneOrNull() ?: return CramProgress.EMPTY
        val done = HashSet<CramFacet>()
        val missed = HashMap<CramFacet, Long>()
        for (packId in packIds) {
            for (row in reviews.cramProgress(packId, run.started_at).executeAsList()) {
                val facet = CramFacet(packId, row.item_id, Facet.fromCode(row.facet.toInt()))
                if (row.correct_count > 0) done += facet else missed[facet] = row.last_ts
            }
        }
        return CramProgress(done, missed)
    }

    fun status(target: CramTarget): CramStatus {
        val ids = memberIds(target)
        val facets = HashSet<CramFacet>()
        for (packId in ids) {
            for (key in reviews.selectStateKeys(packId).executeAsList()) {
                facets += CramFacet(packId, key.item_id, Facet.fromCode(key.facet.toInt()))
            }
        }
        val run = library.selectCramRun(target.scope).executeAsOneOrNull()
        if (run == null) return CramStatus(false, facets.size, 0, 0, 0L, null, null, null, 0)
        val today = env.epochDay(env.now())
        var done = 0
        var missed = 0
        var doneBeforeToday = 0
        var doneToday = 0
        for (packId in ids) {
            for (row in reviews.cramProgress(packId, run.started_at).executeAsList()) {
                if (CramFacet(packId, row.item_id, Facet.fromCode(row.facet.toInt())) !in facets) continue
                if (row.correct_count == 0L) {
                    missed++
                    continue
                }
                done++
                val day = env.epochDay(row.first_correct_ts)
                if (day < today) {
                    doneBeforeToday++
                } else if (day == today) {
                    doneToday++
                }
            }
        }
        val examDay = run.exam_day?.toInt()
        val daysLeft = examDay?.takeIf { it >= today }?.let { maxOf(1, it - today) }
        val open = facets.size - doneBeforeToday
        return CramStatus(
            active = true,
            total = facets.size,
            done = done,
            missed = missed,
            startedAt = run.started_at,
            examDate = examDay?.let { LocalDate.fromEpochDays(it).toString() },
            daysLeft = daysLeft,
            quotaToday = daysLeft?.let { (open + it - 1) / it },
            doneToday = doneToday,
        )
    }

    private fun memberIds(target: CramTarget): List<String> {
        if (!target.isGroup) return listOf(target.id)
        val archived =
            library
                .selectLocals()
                .executeAsList()
                .filter { it.archived == 1L }
                .mapTo(HashSet()) { it.pack_id }
        val members =
            library
                .selectMembers()
                .executeAsList()
                .filter { it.group_id == target.id && it.pack_id !in archived }
                .mapTo(HashSet()) { it.pack_id }
        return db.packQueries
            .selectPacks()
            .executeAsList()
            .map { it.id }
            .filter { it in members }
    }

    private fun parse(isoDate: String): Int? =
        try {
            LocalDate.parse(isoDate.trim()).toEpochDays().toInt()
        } catch (e: IllegalArgumentException) {
            null
        }
}
