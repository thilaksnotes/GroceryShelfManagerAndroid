package com.groceryshelfmanager.app.data.local

import androidx.room.Entity
import androidx.room.Index

@Entity(tableName = "items")
data class ItemEntity(
    @androidx.room.PrimaryKey val itemId: String,
    val name: String,
    val category: String = ""
)

@Entity(tableName = "shelf_status", primaryKeys = ["itemId", "location"], indices = [Index("location")])
data class ShelfStatusEntity(
    val itemId: String,
    val location: String,
    val present: Boolean,
    val expiryDate: String = ""
)

@Entity(tableName = "hidden_items")
data class HiddenItemEntity(
    @androidx.room.PrimaryKey val itemId: String,
    val name: String,
    val category: String = "",
    val hiddenAt: String = "",
    val statusBackupJson: String = "[]"
)

@Entity(tableName = "storage_locations")
data class StorageLocationEntity(
    @androidx.room.PrimaryKey val name: String,
    val sortOrder: Int
)

@Entity(tableName = "pending_operations", indices = [Index("status"), Index("createdAt")])
data class PendingOperationEntity(
    @androidx.room.PrimaryKey val operationId: String,
    val operationType: String,
    val entityId: String,
    val payloadJson: String,
    val createdAt: Long,
    val status: String = "PENDING"
)
