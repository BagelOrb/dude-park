package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.domain.detection.TrackMove
import java.time.Instant

/** A loc at [second] seconds, [latitude] north; of the Move [move] if given. */
internal fun loc(second: Long, latitude: Double = 52.0, cls: ActivityClass = ActivityClass.UNKNOWN, move: TrackMove? = null) =
    FixPoint(GeoPoint(latitude, 5.0), Instant.ofEpochSecond(second), 5f, activityClass = cls, move = move)

/** A Move segment from [from] to [to] seconds. */
internal fun move(from: Long, to: Long) = TrackMove(Instant.ofEpochSecond(from), Instant.ofEpochSecond(to), 0.0, 80.0)

/** A stop from [from] to [to] seconds. */
internal fun stop(from: Long, to: Long, latitude: Double = 52.0, cls: ActivityClass = ActivityClass.STILL) =
    FixPoint(GeoPoint(latitude, 5.0), Instant.ofEpochSecond(from), 5f, period = StationaryPeriod(Instant.ofEpochSecond(to), 3), activityClass = cls)

internal fun label(from: Long, to: Long, cls: LabelClass, id: Long = from + 1) = Label(id, from * 1000, to * 1000, cls, null, 0, 0)

internal fun features(points: List<FixPoint>, vararg pieces: ActivityClass) = MapFeatures(
    points, pieces.mapIndexed { i, c -> LinePiece(points[i].position, points[i + 1].position, c) }, camera = CameraTarget.Default,
)
