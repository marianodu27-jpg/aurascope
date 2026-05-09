package com.aurascope.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "permission_events")
data class PermissionEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val packageName: String,
    val permission: String,
    val action: String,        // "GRANT" | "REVOKE"
    val context: String,       // UserContext.name()
    val success: Boolean
)
