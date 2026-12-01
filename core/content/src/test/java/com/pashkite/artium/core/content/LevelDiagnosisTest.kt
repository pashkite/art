package com.pashkite.artium.core.content

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LevelDiagnosisTest {

    private fun r(id: String, score: Int? = null, rating: SelfRating? = null) = DiagnosisTaskResult(id, score, rating)

    @Test
    fun taskSetMatchesSpec_3lines_3circles_box_value_gesture_free() {
        val bySkill = DiagnosisTasks.ALL.groupingBy { it.skill }.eachCount()
        assertThat(bySkill[DiagnosisSkill.LINE]).isEqualTo(3)
        assertThat(bySkill[DiagnosisSkill.CIRCLE]).isEqualTo(3)
        assertThat(bySkill[DiagnosisSkill.PERSPECTIVE]).isEqualTo(1)
        assertThat(bySkill[DiagnosisSkill.VALUE]).isEqualTo(1)
        assertThat(bySkill[DiagnosisSkill.GESTURE]).isEqualTo(1)
        assertThat(bySkill[DiagnosisSkill.FREE]).isEqualTo(1)
        assertThat(DiagnosisTasks.ALL.map { it.id }.toSet()).hasSize(10)
    }

    @Test
    fun skippingEverything_reportsAllUnmeasured_noAssumedNumbers() {
        val report = LevelDiagnosisEngine.report(emptyList(), confidenceSelfCheck = 3, preferredGoalTrack = "")
        assertThat(report.findings.map { it.status }.toSet()).containsExactly(FindingStatus.UNMEASURED)
        assertThat(report.findings.all { it.meanScore == null }).isTrue()
        // Spec: no diagnosis -> basics recommended, and the reason says it was not measured.
        assertThat(report.recommendedTrackIds).containsExactly("F01")
        assertThat(report.rationaleKo.joinToString()).contains("측정하지 않아")
        assertThat(report.rationaleKo.joinToString()).contains("미측정")
    }

    @Test
    fun measuredScoresDriveRecommendation_andPartialMeasurementIsLabelled() {
        val strong = LevelDiagnosisEngine.report(
            listOf(r("DX-LINE-1", 92), r("DX-LINE-2", 88), r("DX-CIRCLE-1", 85), r("DX-BOX-1", 60)),
            confidenceSelfCheck = 4,
            preferredGoalTrack = "A01",
        )
        val line = strong.findings.single { it.skill == DiagnosisSkill.LINE }
        assertThat(line.status).isEqualTo(FindingStatus.MEASURED)
        assertThat(line.meanScore).isEqualTo(90)
        assertThat(line.measuredTasks).isEqualTo(2)
        assertThat(line.evidenceKo).contains("일부 미측정")
        // Lines/circles stable, box weak -> no F01, but F03/F04, plus the chosen goal.
        assertThat(strong.recommendedTrackIds).containsExactly("F03", "F04", "A01").inOrder()

        val weakLines = LevelDiagnosisEngine.report(listOf(r("DX-LINE-1", 55)), 4, "")
        assertThat(weakLines.recommendedTrackIds).contains("F01")
    }

    @Test
    fun selfRatedSkillsNeverGetAScore_andWeakRatingsRecommendTracks() {
        val report = LevelDiagnosisEngine.report(
            listOf(
                r("DX-LINE-1", 90), r("DX-CIRCLE-1", 90), r("DX-BOX-1", 90),
                r("DX-VALUE-1", rating = SelfRating.STRUGGLED),
                r("DX-GESTURE-1", rating = SelfRating.CONFIDENT),
            ),
            confidenceSelfCheck = 2,
            preferredGoalTrack = "",
        )
        val value = report.findings.single { it.skill == DiagnosisSkill.VALUE }
        assertThat(value.status).isEqualTo(FindingStatus.SELF_RATED)
        assertThat(value.meanScore).isNull()
        assertThat(report.recommendedTrackIds).containsExactly("F05", "F02").inOrder()
        assertThat(report.findings.single { it.skill == DiagnosisSkill.FREE }.status).isEqualTo(FindingStatus.UNMEASURED)
    }
}
