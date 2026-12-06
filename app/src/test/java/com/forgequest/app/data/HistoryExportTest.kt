package com.forgequest.app.data

import com.forgequest.app.data.db.BodyMeasurementEntity
import com.forgequest.app.data.db.SessionEntity
import com.forgequest.app.data.db.SetEntity
import com.forgequest.app.data.db.WeightEntity
import com.forgequest.app.data.export.HistoryExport
import com.forgequest.app.domain.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HistoryExportTest {
    private fun set(id: Long, session: Long, pos: Int, idx: Int, reps: Int? = null, kg: Float? = null, seconds: Int? = null,
                    type: String = "WORKING", effort: String = "", pr: Boolean = false, note: String = "", ex: String = "bench") =
        SetEntity(id = id, sessionId = session, exerciseId = ex, itemPosition = pos, block = "Main", circuit = false, setIndex = idx,
            targetLabel = "", reps = reps, seconds = seconds, weightKg = kg, done = true, isPr = pr, note = note, effort = effort, setType = type)

    @Test
    fun setsReadAsTheCoachNoteDescribes() {
        val u = WeightUnit.KG
        assertEquals("W 40×10", HistoryExport.setText(set(1, 1, 0, 0, reps = 10, kg = 40f, type = "WARMUP"), u))
        assertEquals("75×6 PR (Hard) \"left shoulder\"", HistoryExport.setText(set(2, 1, 0, 1, reps = 6, kg = 75f, effort = "HARD", pr = true, note = "left\nshoulder"), u))
        assertEquals("F 70×5", HistoryExport.setText(set(3, 1, 0, 2, reps = 5, kg = 70f, type = "FAILURE", effort = "FAILURE"), u))
        assertEquals("D 50×8 (Failure)", HistoryExport.setText(set(4, 1, 0, 3, reps = 8, kg = 50f, type = "DROPSET", effort = "FAILURE"), u))
        assertEquals("8 reps (PAIN)", HistoryExport.setText(set(5, 1, 0, 4, reps = 8, kg = 0f, effort = "PAIN"), u))
        assertEquals("45s", HistoryExport.setText(set(6, 1, 1, 0, seconds = 45, effort = "OK"), u))
        assertEquals("22.5×8", HistoryExport.setText(set(7, 1, 0, 0, reps = 8, kg = 10.205828f), WeightUnit.LB))
    }

    @Test
    fun fileHasBodyThenWorkoutsNewestFirstAndSkipsUnfinished() {
        val day = LocalDate.of(2026, 12, 5).toEpochDay()
        val sessions = listOf(
            SessionEntity(id = 1, planDayId = null, title = "Push A", epochDay = day - 2, startedAt = 1_000, finishedAt = 1_000 + 52 * 60_000, note = "slept badly"),
            SessionEntity(id = 2, planDayId = null, title = "Pull A", epochDay = day, startedAt = 9_000_000, finishedAt = 9_000_000 + 30 * 60_000),
            SessionEntity(id = 3, planDayId = null, title = "Open", epochDay = day, startedAt = 9_900_000),
        )
        val sets = listOf(set(1, 1, 0, 0, reps = 8, kg = 60f), set(2, 2, 0, 0, reps = 10, ex = "row"))
        val text = HistoryExport.markdown(
            sessions, sets, emptyMap(), emptyMap(),
            weights = listOf(WeightEntity(day, 78.4f, 0)),
            measurements = listOf(BodyMeasurementEntity(epochDay = day, metric = "WAIST", valueCm = 82f, loggedAt = 0)),
            unit = WeightUnit.KG, today = LocalDate.of(2026, 12, 6),
        )
        assertTrue(text.contains("2 workouts · loads in kg"))
        assertTrue(text.contains("- 2026-12-05 Sat: bodyweight 78.4 kg, waist 82 cm"))
        assertTrue(text.contains("### 2026-12-03 Thu · Push A · 52 min\nNote: slept badly\n- bench: 60×8"))
        assertTrue(text.indexOf("Pull A") < text.indexOf("Push A"))
        assertFalse(text.contains("Open"))
    }
}
