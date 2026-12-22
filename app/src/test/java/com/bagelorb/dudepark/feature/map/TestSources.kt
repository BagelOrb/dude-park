package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.FakeLabelActions
import kotlinx.coroutines.Dispatchers

/**
 * No labels or parking marks, and the detection computed where it is asked for: a computation left on a background thread would
 * resume on the main dispatcher after a test has reset it, and fail a later test.
 */
fun onTestThread() = MapSources(actions = FakeLabelActions(), compute = Dispatchers.Unconfined)
