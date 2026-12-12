package it.uniroma1.edgelens.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ObservationDao {
    @Insert
    suspend fun insert(entity: ObservationEntity): Long

    @Query("SELECT * FROM observations ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ObservationEntity>>

    @Query("SELECT * FROM observations WHERE id = :id")
    fun observeById(id: Long): Flow<ObservationEntity?>

    @Query("SELECT * FROM observations WHERE id = :id")
    suspend fun getById(id: Long): ObservationEntity?

    @Query("SELECT * FROM observations WHERE syncState != 'SYNCED' ORDER BY createdAt")
    suspend fun pending(): List<ObservationEntity>

    @Query("UPDATE observations SET syncState = :state, remoteId = :remoteId, syncError = :error WHERE id = :id")
    suspend fun updateSync(id: Long, state: String, remoteId: String?, error: String?)

    @Query("UPDATE observations SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)

    @Query("DELETE FROM observations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM observations ORDER BY createdAt DESC LIMIT 1")
    suspend fun latest(): ObservationEntity?
}

@Dao
interface BenchmarkDao {
    @Insert
    suspend fun insert(entity: BenchmarkEntity): Long

    @Query("SELECT * FROM benchmark_runs ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<BenchmarkEntity>>

    @Query("SELECT * FROM benchmark_runs ORDER BY timestamp")
    suspend fun all(): List<BenchmarkEntity>

    @Query("SELECT AVG(latencyMs) FROM benchmark_runs WHERE tier = :tier AND success = 1")
    suspend fun averageLatency(tier: String): Double?

    @Query("DELETE FROM benchmark_runs")
    suspend fun clear()
}
