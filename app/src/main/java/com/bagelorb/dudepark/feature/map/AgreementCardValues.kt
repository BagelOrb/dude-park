package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.domain.labels.AgreementResult
import kotlin.math.roundToInt

/**
 * What the agreement card shows. A null [percent] is "no labelled time", not 0 %. [previousPercent] is set after a detection setting
 * changed.
 */
data class AgreementCardValues(
    val percent: Int?,
    val previousPercent: Int?,
    val labelledHours: Double,
    val unknownHours: Double,
    val stops: Int,
    val moves: Int,
    val result: AgreementResult,
)

fun percentOf(agreement: Double?): Int? = agreement?.let { (it * 100).roundToInt() }

fun agreementCard(result: AgreementResult, counts: TrackCounts, previous: AgreementResult?): AgreementCardValues = AgreementCardValues(
    percent = percentOf(result.agreement),
    previousPercent = percentOf(previous?.agreement),
    labelledHours = result.labelledMillis / MILLIS_PER_HOUR,
    unknownHours = result.unknownMillis / MILLIS_PER_HOUR,
    stops = counts.stops,
    moves = counts.moves,
    result = result,
)

private const val MILLIS_PER_HOUR = 3_600_000.0
