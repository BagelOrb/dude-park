package com.bagelorb.dudepark.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the user can see a screen of the app, from now on. */
fun appVisibility(context: Context): StateFlow<Boolean> {
    val visible = MutableStateFlow(false)
    (context.applicationContext as Application).registerActivityLifecycleCallbacks(StartedActivities { visible.value = it })
    return visible.asStateFlow()
}

private class StartedActivities(private val onChange: (isAny: Boolean) -> Unit) : Application.ActivityLifecycleCallbacks {
    private val started = mutableSetOf<Activity>()

    override fun onActivityStarted(activity: Activity) {
        started += activity
        onChange(true)
    }

    override fun onActivityStopped(activity: Activity) {
        started -= activity
        onChange(started.isNotEmpty())
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
