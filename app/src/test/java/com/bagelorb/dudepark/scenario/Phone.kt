package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.testing.SimulatedLog
import java.time.Instant
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** What a phone wrote down: what the app would have in its database. */
class Recording(val locs: List<Loc>, val estimates: List<ActivityEstimate>)

/** What Google's Activity Recognition makes of the truth. */
enum class Google {
    /** Right each time, with some doubt. */
    RIGHT,

    /** Like in real logs: half of the time no idea, sometimes only *Tilting*, else right. */
    VAGUE,

    /** No idea at all: 10 for every type and 40 for *Unknown*. */
    CLUELESS,

    /** As [VAGUE], but two minutes behind. */
    LATE,

    /** Takes a vehicle for walking, as when one walks through a train. */
    ON_FOOT,

    /** No estimates: the permission is missing. */
    SILENT,
}

/** What a phone finds when it is asked for a loc without GPS. How good each is, is a guess. */
enum class Network {
    /** Mostly 20 to 60 m off, now and then hundreds. */
    WIFI,

    /** Around a kilometre off, and honest about it. */
    CELL_TOWERS,

    /** Nothing at all, as without a data connection. */
    NONE,
}

/**
 * A phone that records a [TrueDay]. Successive errors of the locs are alike, as real ones are. Indoors the locs come from the network:
 * no speed, less accurate, now and then hundreds of metres off, and honest about it. A share [wildShare] of all locs is far off while
 * claiming to be accurate.
 */
class Phone(
    private val google: Google = Google.VAGUE,
    private val hasSpeeds: Boolean = true,
    private val wildShare: Double = 0.0,
    private val secondsPerLoc: Int = 20,
    private val network: Network = Network.WIFI,
) {
    fun record(day: TrueDay, start: Instant, seed: Long): Recording =
        Recording(locs(day, start, Random(seed)), google.estimates(start, day.moments.size, seed + 1) { second -> day.moments[second].activityClass })

    /** The same phone with another [google] and [network]. */
    fun with(google: Google, network: Network = Network.WIFI) = Phone(google, hasSpeeds, wildShare, secondsPerLoc, network)

    fun estimates(day: TrueDay, start: Instant, seed: Long): List<ActivityEstimate> =
        google.estimates(start, day.moments.size, seed) { second -> day.moments[second].activityClass }

    /**
     * What this phone finds at any second it is asked. The errors go on whether it is asked or not, so two ways of asking meet the same
     * ones and differ only by when they ask. Without GPS the loc comes from the [network].
     */
    fun sky(day: TrueDay, start: Instant, seed: Long): Sky {
        val random = Random(seed)
        val alike = exp(-1 / ERROR_SECONDS)
        var error = Spot(random.nextGaussian(), random.nextGaussian())
        val errors = List(day.moments.size) {
            error.also {
                val fresh = sqrt(1 - alike * alike)
                error = Spot(alike * error.east + fresh * random.nextGaussian(), alike * error.north + fresh * random.nextGaussian())
            }
        }
        return Sky(day.moments.size, isIndoors = { day.moments[it].reception != Reception.SKY }) { second, needsGps ->
            val moment = day.moments[second]
            val seen = if (needsGps) moment else Moment(moment.spot, moment.metersPerSecond, moment.activityClass, Reception.INDOORS)
            val chances = Random(seed * SEED_STEP + second).also { it.nextLong() }
            val worse = if (needsGps) 1.0 else NETWORK_ERROR
            val off = Spot(errors[second].east * worse, errors[second].north * worse)
            val time = start.plusSeconds(second.toLong())
            when {
                moment.reception == Reception.NONE || (!needsGps && network == Network.NONE) -> null
                !needsGps && network == Network.CELL_TOWERS -> cellLoc(moment.spot, time, errors[second])
                else -> loc(seen, time, off, chances).let { it.copy(accuracyMeters = checkNotNull(it.accuracyMeters) * worse.toFloat()) }
            }
        }
    }

    private fun cellLoc(spot: Spot, time: Instant, error: Spot) = Loc(
        latitude = SimulatedLog.latitudeOf(spot.north + error.north * CELL_SIGMA_METERS),
        longitude = SimulatedLog.longitudeOf(spot.east + error.east * CELL_SIGMA_METERS),
        accuracyMeters = (CELL_SIGMA_METERS * RADIUS_68).toFloat(),
        altitudeMeters = null,
        speedMetersPerSecond = null,
        bearingDegrees = null,
        time = time,
        provider = "fused",
        extra = null,
    )

    private fun locs(day: TrueDay, start: Instant, random: Random): List<Loc> {
        val locs = ArrayList<Loc>()
        var east = random.nextGaussian()
        var north = random.nextGaussian()
        var second = 0
        while (second < day.moments.size) {
            val moment = day.moments[second]
            if (moment.reception != Reception.NONE) locs += loc(moment, start.plusSeconds(second.toLong()), Spot(east, north), random)
            val step = secondsPerLoc + random.nextInt(3)
            val alike = exp(-step / ERROR_SECONDS)
            east = alike * east + sqrt(1 - alike * alike) * random.nextGaussian()
            north = alike * north + sqrt(1 - alike * alike) * random.nextGaussian()
            second += step
        }
        return locs
    }

    /** [error] is in standard deviations. */
    private fun loc(moment: Moment, time: Instant, error: Spot, random: Random): Loc {
        val isIndoors = moment.reception == Reception.INDOORS
        val chance = random.nextDouble()
        var sigma = if (isIndoors) 8 + 15 * random.nextDouble() else 3 + 5 * random.nextDouble()
        var claimed = sigma * RADIUS_68
        var off = Spot(error.east * sigma, error.north * sigma)
        if (chance < wildShare) {
            off = farOff(500 + 4500 * random.nextDouble(), random)
            claimed = 20.0
        } else if (isIndoors && chance > 1 - COARSE_SHARE) {
            sigma = 80 + 500 * random.nextDouble()
            claimed = sigma * RADIUS_68
            off = farOff(sigma * RADIUS_68 * random.nextDouble(), random)
        }
        val speed = max(0.0, moment.metersPerSecond + 0.3 * random.nextGaussian()).takeIf { hasSpeeds && !isIndoors && chance >= wildShare }
        return Loc(
            latitude = SimulatedLog.latitudeOf(moment.spot.north + off.north),
            longitude = SimulatedLog.longitudeOf(moment.spot.east + off.east),
            accuracyMeters = claimed.toFloat(),
            altitudeMeters = null,
            speedMetersPerSecond = speed?.toFloat(),
            bearingDegrees = null,
            time = time,
            provider = "fused",
            extra = speed?.let { LocExtra(speedAccuracyMetersPerSecond = 0.5f) },
        )
    }

    private fun farOff(meters: Double, random: Random): Spot {
        val angle = 2 * PI * random.nextDouble()
        return Spot(meters * cos(angle), meters * sin(angle))
    }

    private companion object {
        /** After this long, successive errors have mostly forgotten each other. */
        const val ERROR_SECONDS = 60.0
        const val COARSE_SHARE = 0.05

        /** So much worse than indoors with GPS is a loc without it: mostly 20 to 60 m. */
        const val NETWORK_ERROR = 2.0
        const val CELL_SIGMA_METERS = 800.0
        const val SEED_STEP = 1_000_003L

        /** The radius that holds 68 % of a round normal error, in standard deviations. */
        const val RADIUS_68 = 1.51
    }
}

private const val LATE_SECONDS = 120
private val NO_IDEA = ActivityType.entries.filter { it != ActivityType.TILTING }.associateWith { if (it == ActivityType.UNKNOWN) 40 else 10 }

/** The estimates of so many [seconds] from [start], one every 40 to 100 s; none where [truth] doesn't know what happens. */
fun Google.estimates(start: Instant, seconds: Int, seed: Long, truth: (second: Int) -> ActivityClass?): List<ActivityEstimate> {
    val estimates = ArrayList<ActivityEstimate>()
    if (this == Google.SILENT) return estimates
    val random = Random(seed)
    var second = 5
    while (second < seconds) {
        val seen = if (this == Google.LATE) max(0, second - LATE_SECONDS) else second
        truth(seen)?.let { estimates += ActivityEstimate(start.plusSeconds(second.toLong()), confidences(it, random)) }
        second += 40 + random.nextInt(60)
    }
    return estimates
}

private fun Google.confidences(truth: ActivityClass, random: Random): Map<ActivityType, Int> {
    val mood = random.nextDouble()
    val isVague = this == Google.VAGUE || this == Google.LATE
    return when {
        this == Google.CLUELESS || (isVague && mood < 0.5) -> NO_IDEA
        isVague && mood < 0.6 -> mapOf(ActivityType.TILTING to 100)
        this == Google.ON_FOOT && truth == ActivityClass.VEHICLE -> sure(ActivityClass.ON_FOOT, random)
        else -> sure(truth, random)
    }
}

private fun sure(activityClass: ActivityClass, random: Random): Map<ActivityType, Int> {
    val sure = 70 + random.nextInt(28)
    val doubt = (100 - sure) / 3
    fun of(other: ActivityClass) = if (other == activityClass) sure else doubt
    return mapOf(
        ActivityType.IN_VEHICLE to of(ActivityClass.VEHICLE),
        ActivityType.ON_BICYCLE to of(ActivityClass.BICYCLE),
        ActivityType.ON_FOOT to of(ActivityClass.ON_FOOT),
        ActivityType.WALKING to of(ActivityClass.ON_FOOT),
        ActivityType.STILL to of(ActivityClass.STILL),
    )
}
