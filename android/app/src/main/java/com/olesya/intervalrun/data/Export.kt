package com.olesya.intervalrun.data

import com.olesya.intervalrun.domain.exercise.ExerciseProgress
import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.run.SnapFix
import com.olesya.intervalrun.domain.run.SnapResult
import kotlinx.serialization.Serializable

@Serializable
data class ExportQueueItem(
    val id: Long,
    val position: Int,
    val plan: WorkoutPlan,
    val manual: Boolean,
    val doneWorkoutId: Long?,
)

@Serializable
data class ExportWorkout(
    val id: Long,
    val startedAtMs: Long,
    val type: String,
    val plan: WorkoutPlan?,
    val queueItemId: Long?,
    val meters: Double,
    val seconds: Int,
    val counted: Boolean,
    val knee: Int?,
    val kneeFromKm: Int?,
    val pulseAvg: Int?,
    val pulseMax: Int?,
    val photoUri: String?,
    val results: List<SnapResult>,
    val track: List<SnapFix>,
)

@Serializable
data class ExportGymSet(
    val exerciseId: String,
    val index: Int,
    val weight: Double?,
    val reps: Int?,
    val seconds: Int?,
    val atMs: Long,
    val comment: String?,
)

@Serializable
data class ExportGymSession(
    val id: Long,
    val programId: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val completionPercent: Int,
    val plan: SessionPlan,
    val sets: List<ExportGymSet>,
    val avgPulse: Int? = null,
    val maxPulse: Int? = null,
)

@Serializable
data class ExportStepperBlock(
    val id: Long,
    val sessionId: Long?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val plan: StepperPlan,
    val actualSeconds: List<Int>,
    val feel: String?,
    val avgPulse: Int?,
    val pulseUnknown: Boolean,
    val skipped: Boolean,
    val answered: Boolean,
    val maxPulse: Int? = null,
)

/** Достижение: id, название и когда получено. */
@Serializable
data class ExportAchievement(val id: String, val title: String, val earnedAtMs: Long)

/** Версия формата экспорта: 1 — только бег (без поля), 2 — добавлен зал, 3 — степпер, 4 — достижения. */
const val EXPORT_SCHEMA_VERSION = 4

@Serializable
data class ExportRoot(
    val schemaVersion: Int = EXPORT_SCHEMA_VERSION,
    val queue: List<ExportQueueItem>,
    val workouts: List<ExportWorkout>,
    val exerciseProgress: List<ExerciseProgress>,
    val gymPrograms: List<GymProgram> = emptyList(),
    val gymSessions: List<ExportGymSession> = emptyList(),
    val stepperProgress: StepperProgress? = null,
    val stepperBlocks: List<ExportStepperBlock> = emptyList(),
    val achievements: List<ExportAchievement> = emptyList(),
)
