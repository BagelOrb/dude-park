package com.bagelorb.dudepark.feature.map.maplibre

import androidx.core.graphics.toColorInt
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.accuracyCircle
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** The shaded circles that show how accurate a place is, the same for locs and parking spots. They stay neutral: colour has a meaning. */
internal object AccuracyCircles {
    private const val COLOR = "#757575"
    private const val OPACITY = 0.15f

    fun layer(id: String, source: String): FillLayer = FillLayer(id, source).withProperties(
        fillColor(COLOR.toColorInt()), fillOpacity(OPACITY), fillOutlineColor(COLOR.toColorInt()),
    )

    /** One circle around each of the [places], as wide in metres as it is inaccurate. */
    fun around(places: List<Pair<GeoPoint, Float>>): FeatureCollection =
        features(places.map { (place, meters) -> accuracyCircle(place, meters.toDouble()) })

    fun features(rings: List<List<GeoPoint>>): FeatureCollection = FeatureCollection.fromFeatures(
        rings.map { ring ->
            Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.longitude, it.latitude) })))
        },
    )
}
