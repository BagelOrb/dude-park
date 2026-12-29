package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SpotStoryTest {
    private val drive = ActivityPeriod(100, 200, ActivityClass.VEHICLE)
    private val walk = ActivityPeriod(210, 300, ActivityClass.ON_FOOT)

    @Test
    fun theSpotStandsBetweenTheDriveAndTheWalk() {
        assertEquals(
            listOf(
                StoryStep.Activity(100, 200, ActivityClass.VEHICLE),
                StoryStep.Parked(200),
                StoryStep.Activity(210, 300, ActivityClass.ON_FOOT),
            ),
            spotStory(listOf(walk, drive), 200, 0, 1000),
        )
    }

    @Test
    fun whatIsFarFromTheSpotIsLeftOutAndEqualNeighboursAreOne() {
        val old = ActivityPeriod(0, 50, ActivityClass.STILL)
        val more = ActivityPeriod(320, 400, ActivityClass.ON_FOOT)

        assertEquals(
            listOf(drive.let { StoryStep.Activity(100, 200, it.activityClass) }, StoryStep.Parked(200), StoryStep.Activity(210, 400, ActivityClass.ON_FOOT)),
            spotStory(listOf(old, drive, walk, more), 200, 90, 1000),
        )
    }

    @Test
    fun withoutAnyLogTheSpotIsAllThereIsToTell() {
        assertEquals(listOf(StoryStep.Parked(200)), spotStory(emptyList(), 200, 90, 1000))
    }
}
