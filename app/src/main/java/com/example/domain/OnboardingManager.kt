package com.example.domain

import com.example.model.AppData

/**
 * Ordered steps in the Period Timer v2 guided first-time setup wizard.
 */
enum class OnboardingStep(val index: Int, val shortTitle: String) {
    WELCOME(0, "Welcome"),
    TEACHER_PROFILE(1, "Teacher"),
    ALARMS_AND_SOUND(2, "Alerts"),
    TIMETABLE(3, "Timetable"),
    BELL_TIMINGS(4, "Bells"),
    LAB_AND_FINISH(5, "Finish");

    companion object {
        val totalSteps: Int = entries.size
        fun fromIndex(idx: Int): OnboardingStep = entries.getOrElse(idx.coerceIn(0, entries.lastIndex)) { WELCOME }
    }
}

/**
 * Top-level startup gate ensuring the main app shell never flashes on fresh installs while
 * DataStore resolves whether onboarding is needed.
 */
sealed interface OnboardingGateState {
    data object Loading : OnboardingGateState
    data class ShowWizard(val isRerunMode: Boolean) : OnboardingGateState
    data class Finalizing(
        val teacherName: String,
        val activeStageIndex: Int,
        val progress: Float,
        val statusMessage: String,
        val completedStages: List<String>
    ) : OnboardingGateState
    data object Completed : OnboardingGateState
}

/**
 * Mutable progress state tracked while the user walks through the 6 setup steps.
 */
data class OnboardingWizardState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val isRerunMode: Boolean = false,
    val timetableConfirmed: Boolean = false,
    val timetableSourceLabel: String = "",
    val bellsConfirmed: Boolean = false,
    val bellsSourceLabel: String = ""
)

/**
 * Pure domain helpers for v2 onboarding startup detection and required-step validation.
 */
object OnboardingValidator {

    /**
     * Determines whether onboarding should be shown on startup:
     * - If an explicit onboarding preference has already been saved, obey it.
     * - Otherwise (first time running v2): skip for existing v1 users who already have saved app data,
     *   and show ONLY on brand-new fresh installs.
     */
    fun shouldShowOnStartup(
        savedOnboardingCompleted: Boolean?,
        hasExistingSavedAppData: Boolean
    ): Boolean {
        if (savedOnboardingCompleted != null) {
            return !savedOnboardingCompleted
        }
        return !hasExistingSavedAppData
    }

    fun isTeacherNameValid(teacherName: String): Boolean = teacherName.trim().isNotEmpty()

    fun scheduledClassCount(appData: AppData): Int {
        return appData.tt.values.sumOf { row -> row.count { it.trim().isNotEmpty() } }
    }

    fun isLabRequirementSatisfied(appData: AppData): Boolean {
        if (!appData.labFreeEnabled) return true
        return ComputerLabComparator.hasUploadedTimetable(appData.labTeacherTt)
    }

    fun canAdvanceFromStep(
        step: OnboardingStep,
        appData: AppData,
        wizardState: OnboardingWizardState
    ): Boolean = when (step) {
        OnboardingStep.WELCOME -> true
        OnboardingStep.TEACHER_PROFILE -> isTeacherNameValid(appData.teacher)
        OnboardingStep.ALARMS_AND_SOUND -> true
        OnboardingStep.TIMETABLE -> wizardState.timetableConfirmed && scheduledClassCount(appData) > 0
        OnboardingStep.BELL_TIMINGS -> wizardState.bellsConfirmed && appData.bells.isNotEmpty()
        OnboardingStep.LAB_AND_FINISH -> canFinishSetup(appData, wizardState)
    }

    fun canFinishSetup(
        appData: AppData,
        wizardState: OnboardingWizardState
    ): Boolean {
        return isTeacherNameValid(appData.teacher) &&
            wizardState.timetableConfirmed &&
            scheduledClassCount(appData) > 0 &&
            wizardState.bellsConfirmed &&
            appData.bells.isNotEmpty() &&
            isLabRequirementSatisfied(appData)
    }

    fun blockingReasonForStep(
        step: OnboardingStep,
        appData: AppData,
        wizardState: OnboardingWizardState
    ): String? = when (step) {
        OnboardingStep.TEACHER_PROFILE ->
            if (!isTeacherNameValid(appData.teacher)) "Enter your teacher name to continue." else null
        OnboardingStep.TIMETABLE ->
            if (!wizardState.timetableConfirmed || scheduledClassCount(appData) == 0) {
                "Scan your timetable photo, import an Excel/CSV file, or paste your timetable to continue."
            } else {
                null
            }
        OnboardingStep.BELL_TIMINGS ->
            if (!wizardState.bellsConfirmed || appData.bells.isEmpty()) {
                "Scan your bell timing photo, paste timings, or confirm your school's bell timings to continue."
            } else {
                null
            }
        OnboardingStep.LAB_AND_FINISH -> when {
            !isTeacherNameValid(appData.teacher) -> "Teacher name is required."
            !wizardState.timetableConfirmed || scheduledClassCount(appData) == 0 -> "Weekly timetable setup is required."
            !wizardState.bellsConfirmed || appData.bells.isEmpty() -> "Bell timings setup is required."
            !isLabRequirementSatisfied(appData) -> "Upload the other teacher's timetable (or turn off Computer Lab Free) to finish."
            else -> null
        }
        else -> null
    }
}
