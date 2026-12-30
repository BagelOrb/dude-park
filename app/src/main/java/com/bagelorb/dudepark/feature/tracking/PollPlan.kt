package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.location.Poll
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.confidencePerClass
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant

/** What decides how often locs are asked for (docs/specs/adaptive-sampling.md). */
data class PollRules(
    /** The time between two locs where something may change. */
    val interval: Duration,
    /** The time between two locs where nothing is expected to. */
    val sparseInterval: Duration,
    /** Faster than this nobody parks within a few minutes. */
    val fastMetersPerMinute: Double,
    /** How long the estimates have to say *On foot* for a walk to go on, and how long a change of class is watched closely. */
    val steadyTime: Duration,
    /** How long the locs have to be of one place. */
    val stayTime: Duration,
    /** Within this distance two places are the same; a loc less accurate than this can't tell. */
    val nearMeters: Double,
    /** Up to this pace it can be a walk. */
    val walkMetersPerMinute: Double,
    /** From this confidence an estimate says how one moves. */
    val surePercent: Int,
)

/**
 * Chooses how to ask for the next loc from what the locs and the estimates showed so far. Sparse in three cases: fast travel, a walk that
 * goes on, and staying in one place. Any doubt ends that. A ride at a normal speed is always watched closely: it can end at any moment,
 * and then the place where the vehicle stands is only as good as the last loc before that.
 */
class PollPlan(private val rules: PollRules, noNetworkAt: Loc? = null) {
    /** Where the user stayed when asking without GPS gave nothing or too coarse a loc, until they are elsewhere. GPS stays on there. */
    var noNetworkAt: Loc? = noNetworkAt
        private set

    private val dense = Poll(rules.interval.toMillis())
    private val sparse = Poll(rules.sparseInterval.toMillis(), minIntervalMillis = dense.intervalMillis, isUrgent = false)

    /** The locs of the last [PollRules.stayTime], and one from before it. */
    private val recent = ArrayDeque<Loc>()

    /** The last class that an estimate was sure of, and since when no estimate was sure of another. */
    private var sureClass: ActivityClass? = null
    private var classSince: Instant = Instant.MIN
    private var lastEstimate: Instant = Instant.MIN

    /** Until then a change of [sureClass] is watched closely. */
    private var closeUntil: Instant = Instant.MIN

    var poll: Poll = dense
        private set

    /** Whether [loc] is worth recording: one without GPS that is too coarse to tell where the user is, isn't, as one with GPS follows. */
    fun onLoc(loc: Loc, usedGps: Boolean): Boolean {
        if (!usedGps && !isAccurate(loc)) {
            onNoNetwork()
            return false
        }
        if (isAccurate(loc) && noNetworkAt?.let { meters(it, loc) > rules.nearMeters } == true) noNetworkAt = null
        recent.addLast(loc)
        while (recent.size > 1 && recent[1].time <= loc.time - rules.stayTime) recent.removeFirst()
        poll = when {
            isFast() -> sparse

            loc.time < closeUntil -> dense

            // Without estimates only the locs can tell that one leaves, so then they have to be good.
            isStaying() -> sparse.copy(needsGps = noNetworkAt != null || Duration.between(lastEstimate, loc.time) > rules.sparseInterval)

            isWalking() -> sparse

            else -> dense
        }
        return true
    }

    private fun onNoNetwork() {
        noNetworkAt = recent.lastOrNull(::isAccurate)
        poll = dense
    }

    /** An estimate can only make the locs come sooner: whether they can do with less, the next one shows. */
    fun onEstimate(estimate: ActivityEstimate) {
        lastEstimate = estimate.time
        val seen = estimate.activityClass()?.takeIf { estimate.confidencePerClass().getValue(it) >= rules.surePercent }
        if (seen != null && seen != sureClass) {
            sureClass = seen
            classSince = estimate.time
            closeUntil = estimate.time + rules.steadyTime
            poll = dense
        }
        val last = recent.lastOrNull()
        val waited = if (last == null) Duration.ZERO else Duration.between(last.time, estimate.time)
        when {
            // Sooner than with GPS, so that one with GPS comes before there is a recording gap.
            !poll.needsGps && waited > rules.sparseInterval + rules.interval -> onNoNetwork()

            waited > rules.sparseInterval.multipliedBy(2) -> poll = dense // no locs come in this way
        }
    }

    /** Whether the last two moves were, as one loc far off mustn't count, and the phone itself doesn't say that it goes slower. */
    private fun isFast(): Boolean = recent.size > 2 && listOf(recent.lastIndex - 1, recent.lastIndex).all { i ->
        val speed = recent[i].speedMetersPerSecond
        paceTo(i) >= rules.fastMetersPerMinute && (speed == null || speed * SECONDS_PER_MINUTE >= rules.fastMetersPerMinute)
    }

    /** Whether the estimates have said so for a while and the last two locs agree. */
    private fun isWalking(): Boolean {
        val now = recent.last().time
        val isSaid = sureClass == ActivityClass.ON_FOOT && Duration.between(classSince, now) >= rules.steadyTime &&
            Duration.between(lastEstimate, now) <= rules.sparseInterval
        if (!isSaid || recent.size < 2) return false
        val pace = paceTo(recent.lastIndex)
        return pace > 0 && pace <= rules.walkMetersPerMinute
    }

    private fun isStaying(): Boolean {
        val last = recent.last()
        val covers = Duration.between(recent.first().time, last.time) >= rules.stayTime
        return covers && isAccurate(last) && recent.filter(::isAccurate).all { meters(it, last) <= rules.nearMeters }
    }

    private fun isAccurate(loc: Loc) = (loc.accuracyMeters ?: Float.MAX_VALUE) <= rules.nearMeters

    /** In metres a minute, since the loc before [i], beyond the errors of both. */
    private fun paceTo(i: Int): Double {
        val seconds = Duration.between(recent[i - 1].time, recent[i].time).toMillis() / MILLIS_PER_SECOND
        val moved = meters(recent[i - 1], recent[i]) - (recent[i - 1].accuracyMeters ?: 0f) - (recent[i].accuracyMeters ?: 0f)
        return if (seconds <= 0) 0.0 else moved * SECONDS_PER_MINUTE / seconds
    }

    private fun meters(a: Loc, b: Loc) = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)

    private companion object {
        const val SECONDS_PER_MINUTE = 60
        const val MILLIS_PER_SECOND = 1000.0
    }
}
