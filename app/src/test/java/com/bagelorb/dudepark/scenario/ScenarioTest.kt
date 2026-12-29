package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import java.util.Locale
import java.util.stream.Collectors
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** Made-up days through the detection, classification and park pins of the app, against what really happened in them. */
@Category(TestKind.Simulation::class)
class ScenarioTest {
    @Test
    fun everyScenarioIsAsRightAsItWas() = runTest {
        val failures = ArrayList<String>()
        for (scenario in SCENARIOS) {
            val runs = SEEDS.toList().parallelStream().map { seed -> run(scenario, seed) }.collect(Collectors.toList())
            val all = runs.map { it.confusion }.reduce { a, b -> a + b }
            var right = 0
            var parked = 0
            var extra = 0
            runs.forEach { run ->
                val pins = pinsAfter(run.recording)
                val found = run.day.parked.count { (transport, spot) -> pins.hasNear(transport, spot) }
                right += found
                parked += run.day.parked.size
                extra += pins.size - found
            }
            val percent = checkNotNull(all.rightPercent)
            val result = String.format(
                Locale.ROOT, "%-24s right %5.1f %%  covered %5.1f %%  worst %-24s pins %d of %d, %d extra", scenario.name, percent, all.coveredPercent, all.worst, right, parked, extra,
            )
            println(result)
            val least = scenario.least
            val isClassWorse = percent < least.rightPercent || all.coveredPercent < least.coveredPercent
            val isPinWorse = right < least.pins || extra > least.extraPins
            if (isClassWorse || isPinWorse) failures += result
        }
        assertEquals("", failures.joinToString("\n"))
    }

    private class Run(val day: TrueDay, val recording: Recording, val confusion: Confusion)

    private fun run(scenario: Scenario, seed: Int): Run {
        val day = TrueDay(seed * 1000L).apply(scenario.day)
        val recording = scenario.phone.record(day, START, seed * 1000L + 1)
        return Run(day, recording, compare(day.periods(START), analyse(recording).periods))
    }

    private companion object {
        val START: Instant = Instant.parse("2026-03-02T07:00:00Z")
        val SEEDS = 1..10
    }
}
