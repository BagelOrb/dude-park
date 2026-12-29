package com.bagelorb.dudepark.feature.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class RestoreSummaryTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun theMessageNamesEverythingAddedAndCountsAllThatWasAlreadyThere() {
        val result = RestoreResult.Restored(
            locsAdded = 1, locsSkipped = 2, estimatesAdded = 3, estimatesSkipped = 4, marksAdded = 7, marksSkipped = 8,
            pinsAdded = 9, pinsSkipped = 10,
        )

        assertEquals("Restored 1 locs, 3 activity estimates, 7 parking marks and 9 park pins (24 already present)", restoreSummary(resources, result))
    }
}
