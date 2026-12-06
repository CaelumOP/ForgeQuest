package com.forgequest.app.data.export

import com.forgequest.app.data.db.BodyMeasurementEntity
import com.forgequest.app.data.db.ExerciseEntity
import com.forgequest.app.data.db.SessionEntity
import com.forgequest.app.data.db.SetEntity
import com.forgequest.app.data.db.WeightEntity
import com.forgequest.app.domain.SetEffort
import com.forgequest.app.domain.SetType
import com.forgequest.app.domain.WeightUnit
import com.forgequest.app.domain.WorkoutScore
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The whole training journal as one Markdown file, written for an AI coach (the person's own Gemini chat).
 * The structure and tags are always English with Western digits, whatever the app language, so the
 * coach reads every export the same way; exercise names, workout titles and notes stay as the person wrote them.
 */
object HistoryExport {
    private val DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd EEE", Locale.US)

    fun fileName(today: LocalDate): String = "forgequest-history-${today.format(DateTimeFormatter.ISO_DATE)}.md"

    fun markdown(
        sessions: List<SessionEntity>,
        doneSets: List<SetEntity>,
        exercises: Map<String, ExerciseEntity>,
        scores: Map<Long, WorkoutScore.Result>,
        weights: List<WeightEntity>,
        measurements: List<BodyMeasurementEntity>,
        unit: WeightUnit,
        today: LocalDate,
        titleOf: (String) -> String = { it },
    ): String = buildString {
        val finished = sessions.filter { it.finishedAt != null }.sortedByDescending { it.startedAt }
        val setsBySession = doneSets.filter { it.done }.groupBy { it.sessionId }

        appendLine("# ForgeQuest training history")
        appendLine()
        appendLine("Exported ${today.format(DateTimeFormatter.ISO_DATE)} · ${finished.size} workouts · loads in ${unit.code}, body measurements in cm.")
        appendLine()
        appendLine("> Note for the coach: this is my workout log from the ForgeQuest app, newest workout first.")
        appendLine("> Each exercise line lists its sets in order as weight×reps (or reps only for bodyweight, or seconds for holds).")
        appendLine("> Tags: W = warm-up, D = drop set, F = taken to failure, RP = rest-pause, PR = personal record.")
        appendLine("> (Easy) / (Hard) / (Failure) / (PAIN) = how the set felt; untagged sets felt OK. Quoted text is my own note.")
        appendLine("> \"score N/10\" is the app's own rating of the workout (4-10), based on sets done vs planned, progress and PRs.")
        appendLine()

        body(weights, measurements, unit)

        appendLine("## Workouts")
        appendLine()
        for (s in finished) {
            val head = mutableListOf(LocalDate.ofEpochDay(s.epochDay).format(DAY), titleOf(s.title))
            s.finishedAt?.let { head += "${((it - s.startedAt) / 60_000).coerceAtLeast(1)} min" }
            scores[s.id]?.takeIf { it.showNumber }?.let { head += "score ${it.score}/10" }
            appendLine("### ${head.joinToString(" · ")}")
            oneLine(s.note)?.let { appendLine("Note: $it") }
            val sets = setsBySession[s.id].orEmpty()
            if (sets.isEmpty()) appendLine("- (no sets ticked)")
            sets.sortedWith(compareBy({ it.itemPosition }, { it.setIndex }))
                .groupBy { it.itemPosition to it.exerciseId }
                .forEach { (key, exSets) ->
                    val name = exercises[key.second]?.name ?: key.second
                    appendLine("- $name: ${exSets.joinToString(" · ") { setText(it, unit) }}")
                }
            appendLine()
        }
    }

    /** Bodyweight and tape measurements, oldest first, one line per day; left out when nothing was logged. */
    private fun StringBuilder.body(weights: List<WeightEntity>, measurements: List<BodyMeasurementEntity>, unit: WeightUnit) {
        if (weights.isEmpty() && measurements.isEmpty()) return
        val byDay = sortedMapOf<Long, MutableList<String>>()
        weights.forEach { byDay.getOrPut(it.epochDay) { mutableListOf() } += "bodyweight ${unit.number(it.kg)} ${unit.code}" }
        measurements.sortedBy { it.loggedAt }.groupBy { it.epochDay to it.metric }.forEach { (key, list) ->
            // The last entry of the day for a metric wins, like the Measurements screen.
            val cm = "%.1f".format(Locale.US, list.last().valueCm).removeSuffix(".0")
            byDay.getOrPut(key.first) { mutableListOf() } += "${key.second.lowercase(Locale.US)} $cm cm"
        }
        appendLine("## Body")
        appendLine()
        byDay.forEach { (day, items) -> appendLine("- ${LocalDate.ofEpochDay(day).format(DAY)}: ${items.joinToString(", ")}") }
        appendLine()
    }

    /** One set as it reads in the export, e.g. `W 40×10`, `75×6 PR (Hard) "left shoulder"`, `45s`, `12 reps`. */
    internal fun setText(set: SetEntity, unit: WeightUnit): String {
        val load = set.weightKg?.takeIf { it > 0f }?.let(unit::number)
        val amount = when {
            set.reps != null && load != null -> "$load×${set.reps}"
            set.reps != null -> "${set.reps} reps"
            set.seconds != null && load != null -> "$load×${set.seconds}s"
            set.seconds != null -> "${set.seconds}s"
            load != null -> load
            else -> "done"
        }
        val tag = when {
            set.setType == SetType.WARMUP.name || WorkoutScore.isWarmUp(set.block) -> "W"
            set.setType == SetType.DROPSET.name -> "D"
            set.setType == SetType.FAILURE.name -> "F"
            set.setType == SetType.RESTPAUSE.name -> "RP"
            else -> null
        }
        val effort = SetEffort.parse(set.effort)
        // OK is the untagged default; a FAILURE set already carries F. Pain is loud so the coach can't miss it.
        val feel = when (effort) {
            SetEffort.OK -> null
            SetEffort.FAILURE -> "(Failure)".takeIf { tag != "F" }
            SetEffort.PAIN -> "(PAIN)"
            else -> "(${effort.name.lowercase(Locale.US).replaceFirstChar { it.uppercase() }})"
        }
        return listOfNotNull(tag, amount, "PR".takeIf { set.isPr }, feel, oneLine(set.note)?.let { "\"$it\"" }).joinToString(" ")
    }

    /** A note squeezed onto one line, so it can't break the Markdown; null when blank. */
    private fun oneLine(note: String): String? = note.replace(Regex("\\s+"), " ").replace('"', '\'').trim().ifEmpty { null }
}
