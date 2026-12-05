package com.olesya.intervalrun.ui.history

import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.IntervalColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HistoryDotsTest {
    @Test fun colourByWorkoutType() {
        assertEquals(IntervalColors.Interval, runDotColor(WorkoutType.INTERVAL)) // коралловый
        assertEquals(IntervalColors.Easy, runDotColor(WorkoutType.EASY)) // голубой
        assertEquals(IntervalColors.Light, runDotColor(WorkoutType.LIGHT)) // мятный
        assertEquals(AppColors.Muted, runDotColor(WorkoutType.FREE)) // нейтральный
        // Зал — оттенок своей программы; своя / импортированная — общий индиго.
        assertEquals(GymColors.programAccent("legs"), gymDotColor("legs"))
        assertEquals(GymColors.Indigo, gymDotColor("myprogram_3"))
        assertEquals(4, listOf("general", "arms", "old", "legs").map(::gymDotColor).toSet().size)
        // «Только степпер» — свой цвет, не как у бега и зала.
        val others = WorkoutType.entries.map(::runDotColor) + listOf("general", "arms", "old", "legs").map(::gymDotColor)
        others.forEach { assertNotEquals(it, STEPPER_DOT) }
    }

    private fun entry(at: Long, kind: EntryKind) = HistoryEntry("k$at$kind", at, kind, at, activityDot(kind), "", "")

    @Test fun oneDotPerActivityRunGymStepper() {
        val run = entry(3, EntryKind.RUN)
        val gym = entry(1, EntryKind.GYM)
        val step = entry(2, EntryKind.STEPPER)
        // Три активности — три точки, у каждой свой цвет.
        val all = dayDots(listOf(step, run, gym))
        assertEquals(listOf(EntryKind.RUN, EntryKind.GYM, EntryKind.STEPPER), all.kinds)
        assertEquals(3, all.colors.toSet().size)
        // Зал и степпер в один день (в том числе старый блок из тренировки зала) — две точки.
        assertEquals(listOf(EntryKind.GYM, EntryKind.STEPPER), dayDots(listOf(gym, step)).kinds)
        // Две тренировки одного вида — всё равно одна точка этой активности.
        assertEquals(listOf(EntryKind.GYM), dayDots(listOf(gym, entry(5, EntryKind.GYM))).kinds)
        assertEquals(emptyList<EntryKind>(), dayDots(emptyList()).kinds)
        // Цвета активностей различаются между собой и совпадают с легендой.
        assertEquals(STEPPER_DOT, activityDot(EntryKind.STEPPER))
        assertNotEquals(activityDot(EntryKind.RUN), activityDot(EntryKind.GYM))
    }
}
