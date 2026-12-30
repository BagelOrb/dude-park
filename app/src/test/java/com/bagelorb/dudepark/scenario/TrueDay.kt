package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import java.util.Random
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How well a phone can tell where it is: under the sky, inside a building, or not at all (a tunnel, or tracking is off). */
enum class Reception { SKY, INDOORS, NONE }

/** Metres east and north of a fixed point. */
data class Spot(val east: Double, val north: Double) {
    fun metersTo(other: Spot): Double = hypot(other.east - east, other.north - north)
}

/** A [Spot] in kilometres, the unit the scenarios are written in. */
fun km(east: Double, north: Double) = Spot(east * 1000, north * 1000)

/** A vehicle left at [spot], so many [second]s after the day began. */
class TrueParking(val transport: Transport, val spot: Spot, val second: Int)

/** What is true at one second. */
class Moment(val spot: Spot, val metersPerSecond: Double, val activityClass: ActivityClass, val reception: Reception)

/** How something moves: its cruising speed, how fast it gets there, and the halts it makes on the way. */
class Motion(
    val activityClass: ActivityClass,
    val kmh: Double,
    val metersPerSecondSquared: Double,
    val metersBetweenHalts: Double? = null,
    val haltSeconds: IntRange = 0..0,
)

/**
 * What someone really does, second by second: each leg starts where the last one ended. A leg speeds up, brakes for its halts, and
 * bends off the straight line a little, as roads do. [parked] is where the tracked car and bicycle stand at the end.
 */
class TrueDay(seed: Long) {
    private val random = Random(seed)
    private var legStart = 0
    val moments = ArrayList<Moment>()
    val parked = LinkedHashMap<Transport, Spot>()

    /** Every time the tracked car or bicycle was left, also where it stood only for a while. */
    val parkings = ArrayList<TrueParking>()
    var spot = Spot(0.0, 0.0)
        private set

    fun stay(minutes: Int, reception: Reception = Reception.INDOORS) = still(minutes * 60, ActivityClass.STILL, reception)

    fun walk(to: Spot, kmh: Double = 4.8) = move(to, Motion(ActivityClass.ON_FOOT, kmh, 1.0))

    /** A walk that keeps stopping to look at something. */
    fun stroll(to: Spot) = move(to, Motion(ActivityClass.ON_FOOT, 3.2, 1.0, metersBetweenHalts = 150.0, haltSeconds = 10..60))

    fun run(to: Spot) = move(to, Motion(ActivityClass.ON_FOOT, 10.0, 1.0))

    fun cycle(to: Spot, kmh: Double = 17.0) {
        move(to, Motion(ActivityClass.BICYCLE, kmh, 0.7, metersBetweenHalts = 900.0, haltSeconds = 5..45))
        park(Transport.BICYCLE)
    }

    fun driveInTown(to: Spot, kmh: Double = 42.0) = drive(to, Motion(ActivityClass.VEHICLE, kmh, 1.8, 600.0, 10..70))

    fun driveInAJam(to: Spot) = drive(to, Motion(ActivityClass.VEHICLE, 18.0, 1.2, 120.0, 5..40))

    fun driveOnTheMotorway(to: Spot) = drive(to, Motion(ActivityClass.VEHICLE, 115.0, 1.5))

    /** A vehicle that someone else drives, so that it isn't parked anywhere; it halts every [kmBetweenHalts]. */
    fun ride(to: Spot, kmh: Double, kmBetweenHalts: Double? = null, haltSeconds: IntRange = 0..0, reception: Reception = Reception.SKY) =
        move(to, Motion(ActivityClass.VEHICLE, kmh, 0.7, kmBetweenHalts?.times(1000), haltSeconds), reception)

    private fun drive(to: Spot, motion: Motion) {
        move(to, motion)
        park(Transport.VEHICLE)
    }

    private fun park(transport: Transport) {
        parked[transport] = spot
        if (parkings.lastOrNull().let { it?.transport == transport && it.second == legStart }) parkings.removeAt(parkings.lastIndex) // drove on
        parkings += TrueParking(transport, spot, moments.size)
    }

    private fun still(seconds: Int, activityClass: ActivityClass, reception: Reception) =
        repeat(seconds) { moments += Moment(spot, 0.0, activityClass, reception) }

    private fun move(to: Spot, motion: Motion, reception: Reception = Reception.SKY) {
        val from = spot
        legStart = moments.size
        val length = from.metersTo(to)
        val bend = length * 0.06 * random.nextGaussian().coerceIn(-1.5, 1.5)
        var done = 0.0
        var speed = 0.0
        var mood = 0.0
        var haltAt = nextHalt(0.0, motion)
        while (done < length) {
            mood = 0.98 * mood + 0.02 * random.nextGaussian()
            val cruising = motion.kmh / 3.6 * (1 + mood)
            val braking = sqrt(2 * motion.metersPerSecondSquared * (min(haltAt, length) - done))
            speed = max(0.3, min(min(speed + motion.metersPerSecondSquared, cruising), braking))
            done = min(done + speed, length)
            val next = onTheWay(from, to, bend, done / length)
            val metersPerSecond = spot.metersTo(next) // a bit more than [speed] in a bend
            spot = next
            moments += Moment(spot, metersPerSecond, motion.activityClass, reception)
            if (done >= haltAt && done < length) {
                still(motion.haltSeconds.first + random.nextInt(motion.haltSeconds.last - motion.haltSeconds.first + 1), motion.activityClass, reception)
                speed = 0.0
                haltAt = nextHalt(done, motion)
            }
        }
        spot = to
    }

    private fun nextHalt(done: Double, motion: Motion): Double =
        motion.metersBetweenHalts?.let { done + it * (0.7 + 0.6 * random.nextDouble()) } ?: Double.MAX_VALUE

    private fun onTheWay(from: Spot, to: Spot, bend: Double, share: Double): Spot {
        val length = max(1.0, from.metersTo(to))
        val aside = bend * sin(PI * share) + bend / 3 * sin(3 * PI * share)
        val east = (to.east - from.east) / length
        val north = (to.north - from.north) / length
        return Spot(from.east + east * length * share - north * aside, from.north + north * length * share + east * aside)
    }
}
