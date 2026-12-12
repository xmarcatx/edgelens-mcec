package it.uniroma1.edgelens.ui

import it.uniroma1.edgelens.data.ObservationStore
import it.uniroma1.edgelens.data.SyncReport
import it.uniroma1.edgelens.data.local.BenchmarkEntity
import it.uniroma1.edgelens.domain.AnalysisResult
import it.uniroma1.edgelens.domain.CloudObservation
import it.uniroma1.edgelens.domain.DeviceOrientation
import it.uniroma1.edgelens.domain.Observation
import it.uniroma1.edgelens.domain.ProcessingTier
import it.uniroma1.edgelens.domain.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {

    private fun obs(id: Long, state: SyncState) = Observation(
        id = id, imagePath = "/tmp/$id.jpg", createdAt = id, location = null, orientation = DeviceOrientation(),
        weather = null, syncState = state, remoteId = null, note = "",
        analysis = AnalysisResult(ProcessingTier.EDGE, emptyList(), 1.0, 1.0, 0.1, 0, null, 50.0, 20.0, 1000, 0, "opencv"),
    )

    private class FakeStore : ObservationStore {
        val items = MutableStateFlow<List<Observation>>(emptyList())
        override fun observeAll(): Flow<List<Observation>> = items
        override fun observe(id: Long) = items.map { l -> l.firstOrNull { it.id == id } }
        override fun cloudFeed(): Flow<List<CloudObservation>> = flowOf(emptyList())
        override suspend fun syncPending(): SyncReport {
            val pending = items.value.count { it.syncState != SyncState.SYNCED }
            items.value = items.value.map { it.copy(syncState = SyncState.SYNCED) }
            return SyncReport(viaEdge = pending, viaFirebase = 0, failed = 0)
        }
        override suspend fun delete(id: Long) { items.value = items.value.filterNot { it.id == id } }
        override suspend fun updateNote(id: Long, note: String) = Unit
    }

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun pendingCount_andSyncNow_updateState() = runTest {
        val store = FakeStore().apply { items.value = listOf(obs(1, SyncState.PENDING), obs(2, SyncState.SYNCED), obs(3, SyncState.FAILED)) }
        var scheduled = 0
        val vm = HistoryViewModel(store, scheduleSync = { scheduled++ })
        // WhileSubscribed flows need a collector
        val jobs = listOf(
            backgroundScope.launch { vm.pendingCount.collect {} },
            backgroundScope.launch { vm.observations.collect {} },
        )
        advanceUntilIdle()
        assertEquals(2, vm.pendingCount.value)
        assertEquals(3, vm.observations.value.size)

        vm.syncNow()
        advanceUntilIdle()
        assertEquals(0, vm.pendingCount.value)
        assertTrue(vm.message.value!!.startsWith("Synced 2"))

        vm.syncInBackground()
        assertEquals(1, scheduled)
        jobs.forEach { it.cancel() }
    }

    @Test fun benchmarkSummary_groupsByTier() {
        val rows = listOf(
            BenchmarkEntity(sessionId = "s", tier = "DEVICE", timestamp = 1, latencyMs = 100.0, serverMs = null, bytesSent = 0, bytesReceived = 0, success = true),
            BenchmarkEntity(sessionId = "s", tier = "EDGE", timestamp = 2, latencyMs = 40.0, serverMs = 10.0, bytesSent = 5000, bytesReceived = 0, success = true),
            BenchmarkEntity(sessionId = "s", tier = "EDGE", timestamp = 3, latencyMs = 60.0, serverMs = 10.0, bytesSent = 5000, bytesReceived = 0, success = true, energyMicroAh = 20),
        )
        val stats = BenchmarkViewModel.summarize(rows)
        assertEquals(listOf(ProcessingTier.DEVICE, ProcessingTier.EDGE), stats.map { it.tier })
        assertEquals(50.0, stats[1].meanMs, 1e-9)
        assertEquals(10L, stats[1].energyMicroAh) // 20 µAh over 2 runs
    }
}
