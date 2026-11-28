package com.groceryshelfmanager.app.data.remote

import com.google.gson.annotations.SerializedName

// These fields match the JSON returned by the existing Apps Script getInitialData().
data class CloudSnapshot(
    val locations: List<String> = emptyList(),
    val items: List<CloudItem> = emptyList(),
    val statuses: List<CloudStatus> = emptyList(),
    val hiddenItems: List<CloudHiddenItem> = emptyList(),
    val today: String = ""
)

data class CloudItem(
    val itemId: String,
    val name: String,
    val category: String = ""
)

data class CloudStatus(
    val itemId: String,
    val location: String,
    val present: Boolean,
    val expiryDate: String = ""
)

data class CloudHiddenItem(
    val itemId: String,
    val name: String,
    val category: String = "",
    val hiddenAt: String = "",
    // Supplied by Apps Script getInitialData() for restoring a hidden item's shelf records.
    val statusBackupJson: String = "[]"
)

data class PendingOperation(
    val operationId: String,
    val operationType: String,
    val entityId: String,
    val payloadJson: String,
    val createdAt: Long,
    val status: String = "PENDING"
)

data class AndroidSyncRequest(val operations: List<PendingOperation>)
data class SyncOperationResult(val operationId: String, val success: Boolean, val error: String = "")
data class AndroidSyncResponse(
    val ok: Boolean = false,
    val results: List<SyncOperationResult> = emptyList(),
    val error: String = ""
)
