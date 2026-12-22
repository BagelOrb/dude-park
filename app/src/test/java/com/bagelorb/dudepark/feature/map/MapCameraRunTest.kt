package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.TimeFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/** What one map is given: the padding, the saved place and the camera's moves. */
class MapCameraRunTest {
    private val calls = mutableListOf<Any>()
    private val driver = object : CameraDriver {
        override fun setBottomPadding(px: Float) {
            calls += px
        }

        override fun restore(place: CameraPlace) {
            calls += place
        }

        override fun savePlaces(save: (CameraPlace) -> Unit) {
            calls += "save"
        }

        override fun execute(move: CameraMove) {
            calls += move
        }
    }
    private val camera = MapCamera()
    private val newest = GeoPoint(52.0, 5.0)
    private val input = CameraInput(
        MapWindowKey(TimeFilter.All, null), true, CameraTarget.Default, emptyList(), null, false, follow = newest, request = null,
    )

    @Test
    fun aNewMapGetsThePaddingThenTheSavedPlaceThenTheMoves() {
        val place = CameraPlace(52.0, 5.0, 12.0, 0.0, 0.0)
        camera.place = place

        MapCameraRun(driver, camera).update(input, 100f) {}

        assertEquals(listOf(100f, place, "save", CameraMove.Show(CameraTarget.Default), CameraMove.Centre(newest)), calls)
    }

    @Test
    fun aChangeOfThePaddingAloneMovesNothingElse() {
        val run = MapCameraRun(driver, camera)
        var handled = 0
        run.update(input, 0f) { handled++ }
        calls.clear()

        run.update(input, 100f) { handled++ }

        assertEquals(listOf<Any>(100f), calls)
        assertEquals(1, handled)
    }
}
