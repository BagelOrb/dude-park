package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass.BICYCLE
import com.bagelorb.dudepark.core.model.ActivityClass.ON_FOOT
import com.bagelorb.dudepark.core.model.ActivityClass.VEHICLE
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ScoringTest {
    @Test
    fun theScoreIsTheShareOfTheTimeThatBothCover() {
        val truth = listOf(ActivityPeriod(0, 100, ON_FOOT), ActivityPeriod(100, 200, VEHICLE))
        // Right from 50 to 100 and from 150 to 200; wrong from 100 to 110; from 110 to 150 and after 200 only one of them says something.
        val found = listOf(ActivityPeriod(50, 110, ON_FOOT), ActivityPeriod(150, 300, VEHICLE))

        val score = compare(truth, found)

        assertEquals(100.0 * 100 / 110, score.rightPercent!!, 1e-9)
        assertEquals(VEHICLE to ON_FOOT, score.worst)
        assertEquals(100.0 * 110 / 200, score.coveredPercent, 1e-9)
    }

    @Test
    fun scoresAddUpByTime() {
        val right = compare(listOf(ActivityPeriod(0, 300, BICYCLE)), listOf(ActivityPeriod(0, 300, BICYCLE)))
        val wrong = compare(listOf(ActivityPeriod(0, 100, BICYCLE)), listOf(ActivityPeriod(0, 100, VEHICLE)))

        assertEquals(75.0, (right + wrong).rightPercent!!, 1e-9)
    }

    @Test
    fun nothingTrackedHasNoScore() = assertNull(compare(listOf(ActivityPeriod(0, 100, ON_FOOT)), emptyList()).rightPercent)
}
