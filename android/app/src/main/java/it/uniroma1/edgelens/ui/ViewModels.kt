package it.uniroma1.edgelens.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.uniroma1.edgelens.EdgeLensApp
import it.uniroma1.edgelens.benchmark.BenchmarkProgress
import it.uniroma1.edgelens.benchmark.BenchmarkRunner
import it.uniroma1.edgelens.data.AnalysisService
import it.uniroma1.edgelens.data.ObservationRepository
import it.uniroma1.edgelens.data.ObservationStore
import it.uniroma1.edgelens.data.WeatherRepository
import it.uniroma1.edgelens.data.firebase.AppUser
import it.uniroma1.edgelens.data.firebase.AuthRepository
import it.uniroma1.edgelens.data.local.BenchmarkDao
import it.uniroma1.edgelens.data.local.BenchmarkEntity
import it.uniroma1.edgelens.data.sensors.LocationRepository
import it.uniroma1.edgelens.data.sensors.OrientationRepository
import it.uniroma1.edgelens.data.settings.AppSettings
import it.uniroma1.edgelens.data.settings.SettingsRepository
import it.uniroma1.edgelens.domain.BenchmarkStats
import it.uniroma1.edgelens.domain.CloudObservation
import it.uniroma1.edgelens.domain.DeviceOrientation
import it.uniroma1.edgelens.domain.GeoPoint
import it.uniroma1.edgelens.domain.Observation
import it.uniroma1.edgelens.domain.OffloadingPolicy
import it.uniroma1.edgelens.domain.ProcessingTier
import it.uniroma1.edgelens.domain.SyncState
import it.uniroma1.edgelens.domain.TierStats
import it.uniroma1.edgelens.ml.DetectionFrame
import it.uniroma1.edgelens.notifications.Notifier
import it.uniroma1.edgelens.sync.SyncWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================== Factory (manual DI)

private fun CreationExtras.app(): EdgeLensApp =
    this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as EdgeLensApp

object AppViewModelProvider {
    val Factory = viewModelFactory {
        initializer { AuthViewModel(app().container.auth) }
        initializer {
            val c = app().container
            val ctx: Context = app()
            CameraViewModel(
                c.analysisService, c.observationRepository, c.location, c.orientation, c.weather,
                c.settings, c.notifier, c.photoDir, scheduleSync = { SyncWorker.enqueue(ctx) },
            )
        }
        initializer {
            val ctx: Context = app()
            HistoryViewModel(app().container.observationRepository, scheduleSync = { SyncWorker.enqueue(ctx) })
        }
        initializer { DetailViewModel(createSavedStateHandle(), app().container.observationRepository) }
        initializer {
            val c = app().container
            BenchmarkViewModel(c.benchmarkRunner, c.database.benchmarkDao(), c.observationRepository, c.settings, c.notifier)
        }
        initializer {
            val c = app().container
            SettingsViewModel(c.settings, c.auth, c.analysisService)
        }
    }
}

// ============================================================== Auth

data class AuthUiState(val loading: Boolean = false, val error: String? = null, val user: AppUser? = null)

class AuthViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState(user = auth.currentUser))
    val state: StateFlow<AuthUiState> = _state.asStateFlow()
    val firebaseEnabled = auth.isFirebaseEnabled

    fun signIn(email: String, password: String) = launchAuth { auth.signIn(email, password) }
    fun signUp(email: String, password: String) = launchAuth { auth.signUp(email, password) }
    fun guest() = launchAuth { auth.signInAnonymously() }

    private fun launchAuth(block: suspend () -> AppUser) {
        viewModelScope.launch {
            _state.value = AuthUiState(loading = true)
            _state.value = try {
                AuthUiState(user = block())
            } catch (e: Exception) {
                AuthUiState(error = e.message ?: "Authentication failed")
            }
        }
    }
}

// ============================================================== Camera

data class CameraUiState(
    val tier: ProcessingTier = ProcessingTier.AUTO,
    val detection: DetectionFrame? = null,
    val processing: Boolean = false,
    val status: String? = null,
    val savedObservationId: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CameraViewModel(
    private val analysis: AnalysisService,
    private val repository: ObservationRepository,
    private val locationRepository: LocationRepository,
    orientationRepository: OrientationRepository,
    private val weather: WeatherRepository,
    private val settings: SettingsRepository,
    private val notifier: Notifier,
    private val photoDir: File,
    private val scheduleSync: () -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    /** Sensors are active only while the camera screen is visible (WhileSubscribed). */
    val orientation: StateFlow<DeviceOrientation> = orientationRepository.orientation()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), DeviceOrientation())

    private val permissionTrigger = MutableStateFlow(0)
    val location: StateFlow<GeoPoint?> = permissionTrigger
        .flatMapLatest { locationRepository.updates() }
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { settings.settings.collect { s -> _state.update { it.copy(tier = s.preferredTier) } } }
    }

    fun onPermissionsChanged() { permissionTrigger.value++ }

    fun selectTier(tier: ProcessingTier) { viewModelScope.launch { settings.setTier(tier) } }

    fun onDetection(frame: DetectionFrame) { _state.update { it.copy(detection = frame) } }

    fun newPhotoFile(): File {
        val name = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return File(photoDir, "IMG_$name.jpg")
    }

    fun onCaptureError(message: String?) { _state.update { it.copy(status = "Capture failed: $message") } }

    fun process(photo: File) {
        viewModelScope.launch {
            _state.update { it.copy(processing = true, status = "Choosing tier…") }
            try {
                val decision = analysis.resolveTier(_state.value.tier, photo.length())
                _state.update { it.copy(status = "Analysing on ${decision.tier} (${decision.reason})") }
                val result = try {
                    analysis.analyze(photo, decision.tier)
                } catch (e: Exception) {
                    if (decision.tier == ProcessingTier.DEVICE) throw e
                    _state.update { it.copy(status = "${decision.tier} unreachable, falling back to DEVICE") }
                    analysis.analyze(photo, ProcessingTier.DEVICE)
                }
                val point = location.value ?: locationRepository.lastKnown()
                val w = point?.let { weather.current(it) }
                val id = repository.save(photo.absolutePath, point, orientation.value, w, result)
                scheduleSync()
                notifier.notify(
                    Notifier.ID_ANALYSIS, "Analysis on ${result.tier}",
                    "${result.topLabel} — ${"%.0f".format(result.latencyMs)} ms",
                )
                _state.update { it.copy(processing = false, status = null, savedObservationId = id) }
            } catch (e: Exception) {
                _state.update { it.copy(processing = false, status = "Error: ${e.message}") }
            }
        }
    }

    fun onNavigatedToDetail() { _state.update { it.copy(savedObservationId = null) } }
}

// ============================================================== History

class HistoryViewModel(private val store: ObservationStore, private val scheduleSync: () -> Unit) : ViewModel() {
    val observations: StateFlow<List<Observation>> = store.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cloudFeed: StateFlow<List<CloudObservation>> = store.cloudFeed()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingCount: StateFlow<Int> = store.observeAll()
        .map { list -> list.count { it.syncState != SyncState.SYNCED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Uploads in background through WorkManager (survives process death). */
    fun syncInBackground() {
        scheduleSync()
        _message.value = "Sync scheduled"
    }

    /** Immediate sync in the ViewModel scope (used by tests and the pull action). */
    fun syncNow() {
        viewModelScope.launch {
            val r = store.syncPending()
            _message.value = "Synced ${r.synced} (edge ${r.viaEdge}, firebase ${r.viaFirebase}), failed ${r.failed}"
        }
    }

    fun clearMessage() { _message.value = null }
}

// ============================================================== Detail

class DetailViewModel(savedState: SavedStateHandle, private val store: ObservationStore) : ViewModel() {
    private val id: Long = checkNotNull(savedState.get<Long>("id"))
    val observation: StateFlow<Observation?> = store.observe(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveNote(note: String) { viewModelScope.launch { store.updateNote(id, note) } }
    fun delete(onDone: () -> Unit) { viewModelScope.launch { store.delete(id); onDone() } }
}

// ============================================================== Benchmark

data class BenchmarkUiState(
    val running: Boolean = false,
    val progress: BenchmarkProgress? = null,
    val message: String? = null,
    val exported: File? = null,
)

class BenchmarkViewModel(
    private val runner: BenchmarkRunner,
    private val dao: BenchmarkDao,
    private val repository: ObservationRepository,
    private val settings: SettingsRepository,
    private val notifier: Notifier,
) : ViewModel() {
    private val _state = MutableStateFlow(BenchmarkUiState())
    val state: StateFlow<BenchmarkUiState> = _state.asStateFlow()

    val stats: StateFlow<List<TierStats>> = dao.observeAll()
        .map { summarize(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val appSettings: StateFlow<AppSettings> = settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    /** Analytical model of the slides for a 300 KB image, shown next to the measures. */
    fun modelEstimates(deadlineMs: Int): OffloadingPolicy.Decision =
        OffloadingPolicy.choose(dataBytes = 300_000, gflop = 0.7, deadlineMs = deadlineMs.toDouble(),
            measuredMs = stats.value.associate { it.tier to it.meanMs.takeIf { m -> m > 0 } })

    fun start(runsPerTier: Int) {
        viewModelScope.launch {
            val photo = repository.latestImage()
            if (photo == null) {
                _state.update { it.copy(message = "Take a photo first: the benchmark uses the latest one") }
                return@launch
            }
            _state.update { it.copy(running = true, message = null) }
            runner.run(photo, runsPerTier).collect { p -> _state.update { it.copy(progress = p) } }
            _state.update { it.copy(running = false, message = "Benchmark completed") }
            notifier.notify(Notifier.ID_BENCHMARK, "Benchmark completed", "$runsPerTier runs per tier on ${photo.name}")
        }
    }

    fun export() {
        viewModelScope.launch { _state.update { it.copy(exported = runner.exportCsv()) } }
    }

    fun onExportShared() { _state.update { it.copy(exported = null) } }

    fun clear() { viewModelScope.launch { dao.clear() } }

    companion object {
        fun summarize(rows: List<BenchmarkEntity>): List<TierStats> =
            rows.groupBy { it.tier }.map { (tier, list) ->
                val energy = list.mapNotNull { it.energyMicroAh }.sum()
                val runsWithEnergy = list.filter { r -> list.any { it.sessionId == r.sessionId && it.energyMicroAh != null } }.size
                BenchmarkStats.summarize(
                    ProcessingTier.valueOf(tier),
                    list.map { BenchmarkStats.Sample(it.latencyMs, it.bytesSent, it.success) },
                    energyMicroAh = if (runsWithEnergy > 0) energy / runsWithEnergy else null,
                )
            }.sortedBy { it.tier.ordinal }
    }
}

// ============================================================== Settings

data class SettingsUiState(val edgeStatus: String? = null, val cloudStatus: String? = null, val saved: Boolean = false)

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val auth: AuthRepository,
    private val analysis: AnalysisService,
) : ViewModel() {
    val appSettings: StateFlow<AppSettings?> = settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()
    val user: AppUser? get() = auth.currentUser
    val firebaseEnabled: Boolean get() = auth.isFirebaseEnabled

    fun save(edgeUrl: String, cloudUrl: String, deadlineMs: Int) {
        viewModelScope.launch {
            settings.update(edgeUrl, cloudUrl, deadlineMs)
            _state.update { it.copy(saved = true) }
        }
    }

    fun testConnections() {
        viewModelScope.launch {
            _state.update { it.copy(edgeStatus = "testing…", cloudStatus = "testing…") }
            val edge = analysis.isReachable(ProcessingTier.EDGE)
            val cloud = analysis.isReachable(ProcessingTier.CLOUD)
            _state.update {
                it.copy(edgeStatus = if (edge) "reachable" else "unreachable", cloudStatus = if (cloud) "reachable" else "unreachable")
            }
        }
    }

    fun signOut() = auth.signOut()
}
