package com.bagelorb.dudepark.scenario

/**
 * What the app reaches now in ten runs of a scenario, with a little room: at least [rightPercent] of the tracked time gets its true
 * class, [coveredPercent] of the true time gets a class at all, [pins] tracked cars and bicycles have a pin where they stand, and at most [extraPins] pins stand elsewhere. Poor numbers mark a
 * known weakness, not a wish: tighten them when the app gets better, and don't loosen them without a reason in the decision log.
 */
class Least(val rightPercent: Int, val pins: Int, val extraPins: Int, val coveredPercent: Int = 99)

/** A day to try the app's algorithms on: what happens in [day], and the [phone] that records it. */
class Scenario(val name: String, val about: String, val least: Least, val phone: Phone = Phone(), val day: TrueDay.() -> Unit)

private val HOME = Spot(0.0, 0.0)

private val journeys = listOf(
    Scenario("bicycle-commute", "By bicycle to work and back", Least(96, 10, 0)) {
        stay(40)
        walk(km(0.05, 0.0))
        cycle(km(4.6, 2.0))
        walk(km(4.7, 2.05))
        stay(90)
        walk(km(4.6, 2.0))
        cycle(km(0.05, 0.0))
        walk(HOME)
        stay(40)
    },
    Scenario("car-errands", "Shopping by car in town, with a short stop on the way back", Least(94, 9, 3)) {
        stay(40)
        walk(km(0.1, 0.05))
        driveInTown(km(7.0, -3.0))
        walk(km(7.15, -3.05))
        stay(35)
        walk(km(7.0, -3.0))
        driveInTown(km(4.0, -1.0))
        walk(km(4.05, -1.0))
        stay(8)
        walk(km(4.0, -1.0))
        driveInTown(km(0.1, 0.05))
        walk(HOME)
        stay(40)
    },
    Scenario("motorway", "60 km on the motorway, without Google's estimates", Least(95, 10, 0), Phone(Google.SILENT)) {
        stay(20)
        walk(km(0.1, 0.0))
        driveInTown(km(3.0, 1.0))
        driveOnTheMotorway(km(58.0, 20.0))
        driveInTown(km(60.0, 22.0))
        walk(km(60.1, 22.0))
        stay(30)
    },
    Scenario("traffic-jam", "An hour of stop and go", Least(39, 0, 10)) {
        stay(20)
        walk(km(0.1, 0.0))
        driveInAJam(km(8.0, 3.0))
        walk(km(8.1, 3.0))
        stay(20)
    },
    Scenario("fast-train", "A train at 160 km/h while Google has no idea", Least(97, 0, 10), Phone(Google.CLUELESS)) { trainTrip(160.0) },
    Scenario("walking-in-the-train", "The same train, but Google says On foot all the way", Least(97, 0, 10), Phone(Google.ON_FOOT)) { trainTrip(160.0) },
    Scenario("train-without-speeds", "A local train; the locs have no speed", Least(97, 0, 10), Phone(hasSpeeds = false)) { trainTrip(90.0, 6.0) },
    Scenario("metro", "The metro: no locs in the tunnel", Least(97, 0, 0, coveredPercent = 79)) {
        stay(20)
        walk(km(0.6, 0.0))
        ride(km(7.0, 4.0), 45.0, 1.2, 25..40, Reception.NONE)
        walk(km(7.5, 4.2))
        stay(30)
    },
    Scenario("city-bus", "A bus that stops every 400 m; Google has no idea", Least(86, 0, 10), Phone(Google.CLUELESS)) {
        stay(20)
        walk(km(0.3, 0.0))
        stay(6, Reception.SKY)
        ride(km(6.0, 3.0), 38.0, 0.4, 10..35)
        walk(km(6.3, 3.0))
        stay(30)
    },
    Scenario("park-and-ride", "By car to the station, by train to work, and all the way back", Least(95, 10, 10)) {
        stay(20)
        walk(km(0.1, 0.0))
        driveInTown(km(5.0, 0.0))
        walk(km(5.25, 0.0))
        stay(8, Reception.SKY)
        ride(km(35.0, 12.0), 130.0, 12.0, 60..120)
        walk(km(35.8, 12.0))
        stay(60)
        walk(km(35.0, 12.0))
        stay(6, Reception.SKY)
        ride(km(5.25, 0.0), 130.0, 12.0, 60..120)
        walk(km(5.0, 0.0))
        driveInTown(km(0.1, 0.0))
        walk(HOME)
        stay(20)
    },
    Scenario("flight", "An hour by plane, at a window seat", Least(97, 0, 10), Phone(Google.CLUELESS)) {
        stay(40)
        ride(km(600.0, 200.0), 780.0)
        walk(km(600.8, 200.0))
        stay(20)
    },
)

private val onFootAndStill = listOf(
    Scenario("run", "A run in the park, from the front door and back", Least(60, 0, 10)) {
        stay(30)
        run(km(3.0, 2.0))
        run(HOME)
        stay(30)
    },
    Scenario("stroll", "A slow walk with many pauses", Least(97, 0, 0)) {
        stay(30)
        stroll(km(1.2, 0.8))
        stay(12, Reception.SKY)
        stroll(HOME)
        stay(30)
    },
    Scenario("fast-bicycle", "A fast e-bike, without Google's estimates", Least(98, 10, 0), Phone(Google.SILENT)) {
        stay(20)
        cycle(km(9.0, 4.0), kmh = 25.0)
        stay(40)
        cycle(HOME, kmh = 25.0)
        stay(20)
    },
    Scenario("racing-bicycle", "A racing bicycle, as fast as a car in town, without estimates; a loc a minute", Least(95, 9, 1), Phone(Google.SILENT, secondsPerLoc = 60)) {
        stay(20)
        cycle(km(12.0, 6.0), kmh = 27.0)
        stay(40)
        cycle(HOME, kmh = 27.0)
        stay(20)
    },
    Scenario("at-home", "Six hours indoors, with coarse network locs", Least(99, 0, 0), Phone(Google.CLUELESS)) { stay(360) },
    Scenario("wild-locs", "Three hours at home, a loc a minute; 1 in 50 is kilometres off but claims to be accurate", Least(97, 0, 3), Phone(wildShare = 0.02, secondsPerLoc = 60)) {
        stay(180)
    },
    Scenario("late-google", "By bicycle and on foot, with Google two minutes behind", Least(97, 10, 0), Phone(Google.LATE)) {
        stay(30)
        cycle(km(3.0, 1.0))
        walk(km(3.6, 1.0))
        stay(30)
        walk(km(3.0, 1.0))
        cycle(HOME)
        stay(30)
    },
)

private fun TrueDay.trainTrip(kmh: Double, kmBetweenHalts: Double = 25.0) {
    stay(20)
    walk(km(0.7, 0.0))
    stay(6, Reception.SKY)
    ride(km(55.0, 20.0), kmh, kmBetweenHalts, 60..150)
    walk(km(55.8, 20.0))
    stay(30)
}

val SCENARIOS: List<Scenario> = journeys + onFootAndStill
