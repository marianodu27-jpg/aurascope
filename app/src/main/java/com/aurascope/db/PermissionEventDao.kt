package com.aurascope.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PermissionEventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PermissionEvent)

    @Query("SELECT * FROM permission_events ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<PermissionEvent>>

    @Query("SELECT * FROM permission_events ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 50): List<PermissionEvent>

    @Query("DELETE FROM permission_events WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("SELECT COUNT(*) FROM permission_events WHERE action = 'GRANT' AND success = 1")
    suspend fun countSuccessfulGrants(): Int

    @Query("SELECT COUNT(*) FROM permission_events WHERE action = 'REVOKE' AND success = 1")
    suspend fun countSuccessfulRevokes(): Int
}
