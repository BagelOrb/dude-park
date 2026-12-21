package com.bagelorb.dudepark.app

import android.app.Application

class DudeParkApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
