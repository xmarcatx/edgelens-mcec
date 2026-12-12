package it.uniroma1.edgelens.di

import android.content.Context
import com.google.firebase.FirebaseApp
import it.uniroma1.edgelens.benchmark.BenchmarkRunner
import it.uniroma1.edgelens.data.AnalysisService
import it.uniroma1.edgelens.data.ObservationRepository
import it.uniroma1.edgelens.data.WeatherRepository
import it.uniroma1.edgelens.data.firebase.AuthRepository
import it.uniroma1.edgelens.data.firebase.FirebaseCloudRepository
import it.uniroma1.edgelens.data.local.AppDatabase
import it.uniroma1.edgelens.data.remote.ApiFactory
import it.uniroma1.edgelens.data.sensors.LocationRepository
import it.uniroma1.edgelens.data.sensors.OrientationRepository
import it.uniroma1.edgelens.data.settings.SettingsRepository
import it.uniroma1.edgelens.ml.MlKitLabeler
import it.uniroma1.edgelens.ml.TfliteClassifier
import it.uniroma1.edgelens.notifications.Notifier
import java.io.File

/** Manual dependency injection: one instance of each repository for the whole app. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** true when google-services.json was provided and Firebase initialised itself. */
    val firebaseEnabled: Boolean = FirebaseApp.getApps(appContext).isNotEmpty()

    val database = AppDatabase.build(appContext)
    val apiFactory = ApiFactory()
    val settings = SettingsRepository(appContext)
    val notifier = Notifier(appContext)

    val auth = AuthRepository(firebaseEnabled)
    val firebaseCloud = FirebaseCloudRepository(firebaseEnabled)
    val location = LocationRepository(appContext)
    val orientation = OrientationRepository(appContext)
    val weather = WeatherRepository { apiFactory.weather }

    val tflite by lazy { TfliteClassifier(appContext) }
    val mlKit by lazy { MlKitLabeler() }

    val analysisService by lazy {
        AnalysisService(apiFactory, settings, auth, database.benchmarkDao(), tflite, mlKit)
    }

    val observationRepository by lazy {
        ObservationRepository(
            database.observationDao(), apiFactory, settings, auth, firebaseCloud,
            uploadDir = File(appContext.cacheDir, "uploads"),
        )
    }

    val benchmarkRunner by lazy { BenchmarkRunner(appContext, analysisService, database.benchmarkDao()) }

    val photoDir: File = File(appContext.filesDir, "photos").apply { mkdirs() }
}
