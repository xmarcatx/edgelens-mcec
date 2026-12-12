package it.uniroma1.edgelens

import android.app.Application
import it.uniroma1.edgelens.di.AppContainer
import it.uniroma1.edgelens.ml.OpenCvProcessor

class EdgeLensApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.createChannel()
        OpenCvProcessor.init()
    }
}
