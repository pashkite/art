package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class HandMode {
    RIGHT,
    LEFT,
}

@Serializable
enum class InputMode {
    STYLUS_AND_TOUCH,
    STYLUS_ONLY,
    TOUCH_ONLY,
}

@Serializable
enum class StudioMode {
    BEGINNER,
    ADVANCED,
}

/** Studio layout on phone-width screens (tablets always show the full palettes). */
@Serializable
enum class MobileStudioLayout {
    /** Floating tool rail only: most room for the canvas. */
    SIMPLE,

    /** Bottom tool bar with every tool, quick size/opacity bar and colour, brush and layer buttons. */
    FULL,
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
data class UserSettings(
    val dailyStudyMinutes: Int = 15,
    val handMode: HandMode = HandMode.RIGHT,
    val inputMode: InputMode = InputMode.STYLUS_AND_TOUCH,
    val sPenOnly: Boolean = false,
    val twoFingerUndoEnabled: Boolean = true,
    val threeFingerRedoEnabled: Boolean = true,
    val timelapseFreeDrawingDefaultOn: Boolean = true,
    val timelapseLearningDefaultOn: Boolean = false,
    val timelapseStorageBudgetMb: Int = 512,
    val aiCritiqueEnabled: Boolean = false,
    val aiDailyLimit: Int = 10,
    val cacheLimitMb: Int = 500,
    val onboardingCompleted: Boolean = false,
    val studioMode: StudioMode = StudioMode.BEGINNER,
    /** Dark by default: the approved studio mockup is dark and artwork colours read truer on grey. */
    val themeMode: ThemeMode = ThemeMode.DARK,
    val selectedGoalTracks: Set<String> = emptySet(),
    /**
     * Shows adult nude figure references (classical sculpture, academic life studies) for learning anatomy
     * and proportion. On by default at the product owner's decision (ADR-0003, replaces the opt-in of
     * PRODUCT_SPEC §65); the user can turn it off. Works showing minors or sexual content are never
     * collected, whatever this setting says.
     */
    val showAdultNudeReferences: Boolean = true,
    val mobileStudioLayout: MobileStudioLayout = MobileStudioLayout.FULL,
    /**
     * "나중에 보정" (ADR-0013): show the line as drawn and smooth it when the pen is lifted, like
     * ibisPaint's "After" correction. Off by default: the line is smoothed while drawing and what is
     * shown is what is kept, as in Clip Studio Paint, Krita, ibisPaint (real time) and MediBang.
     */
    val strokePostCorrection: Boolean = false,
    /** Draws the end of the line a frame ahead, where the pen is expected to be. */
    val penPrediction: Boolean = false,
    /**
     * Shows the pen diagnostics button in the studio (live pressure, tilt and orientation as the device
     * reports them), so a user can check on their own device whether its pen sends tilt. Off by default.
     */
    val penDiagnosticsEnabled: Boolean = false,
    /**
     * Tablet studio (900dp and wider): whether the sub tool panel (brushes and tool properties) and the
     * colour and layer panel are open. Kept across restarts. Below 1100dp the sub tool panel starts
     * closed whatever this says, so the canvas keeps its room; opening it there lasts for that screen.
     */
    val studioSubToolPanelExpanded: Boolean = true,
    val studioColorLayerPanelExpanded: Boolean = true,
)
