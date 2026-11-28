package com.groceryshelfmanager.app.data

import androidx.room.withTransaction
import android.content.Context
import com.google.gson.Gson
import com.groceryshelfmanager.app.data.local.GroceryDatabase
import com.groceryshelfmanager.app.data.local.HiddenItemEntity
import com.groceryshelfmanager.app.data.local.ItemEntity
import com.groceryshelfmanager.app.data.local.PendingOperationEntity
import com.groceryshelfmanager.app.data.local.ShelfStatusEntity
import com.groceryshelfmanager.app.data.local.StorageLocationEntity
import com.groceryshelfmanager.app.data.remote.PendingOperation as RemotePendingOperation
import kotlinx.coroutines.flow.combine
import java.util.UUID

class GroceryRepository(
    private val database: GroceryDatabase,
    private val api: AppsScriptApi,
    context: Context
) {
    private val preferences = context.getSharedPreferences("grocery_sync", Context.MODE_PRIVATE)
    val dao = database.groceryDao()
    private val gson = Gson()
    val dashboardData = combine(
        dao.observeItems(), dao.observeStatuses(), dao.observeLocations(), dao.observePending()
    ) { items, statuses, locations, pending -> DashboardData(items.size, statuses.count { it.present }, statuses, locations.size, pending.size) }

    /** Adds rows from the Master List form, allowing each item its own shelf and expiry date. */
    suspend fun addItems(rows: List<com.groceryshelfmanager.app.NewMasterItem>): AddItemsResult {
        val cleanedRows = rows.map { row ->
            row.copy(
                name = row.name.trim(),
                location = row.location.trim(),
                expiryDate = ExpiryDate.toStorage(row.expiryDate)
            )
        }.filter { it.name.isNotBlank() }
        if (cleanedRows.isEmpty()) return AddItemsResult(0, 0)
        val locations = dao.getAllLocations()
        require(locations.isNotEmpty()) { "No storage locations are available. Download the initial data first." }
        val validLocations = locations.map { it.name }.toSet()
        cleanedRows.forEach { row ->
            require(row.location in validLocations) { "Select a valid storage shelf for ${row.name}." }
        }
        val existingNames = dao.getAllItems().map { it.name.trim().lowercase() }.toMutableSet()
        val accepted = mutableListOf<com.groceryshelfmanager.app.NewMasterItem>()
        var skipped = 0
        cleanedRows.forEach { row ->
            if (existingNames.add(row.name.lowercase())) accepted.add(row) else skipped++
        }
        if (accepted.isEmpty()) return AddItemsResult(0, skipped)

        val now = System.currentTimeMillis()
        val newItems = accepted.map { ItemEntity(UUID.randomUUID().toString(), it.name) }
        val statuses = newItems.zip(accepted).flatMap { (item, row) -> locations.map { location ->
            ShelfStatusEntity(item.itemId, location.name, location.name == row.location,
                if (location.name == row.location) row.expiryDate else "")
        } }
        val operations = newItems.zip(accepted).mapIndexed { index, (item, row) ->
            val payload = mapOf("itemId" to item.itemId, "name" to item.name, "category" to "",
                "location" to row.location, "expiryDate" to row.expiryDate)
            PendingOperationEntity(UUID.randomUUID().toString(), "ADD_ITEM", item.itemId,
                gson.toJson(payload), now + index)
        }
        database.withTransaction { dao.addItemsWithStatuses(newItems, statuses, operations) }
        return AddItemsResult(newItems.size, skipped)
    }

    /** Move an item out of the active list while preserving all shelf status rows for restoration. */
    suspend fun hideItem(itemId: String) {
        val item = dao.getAllItems().firstOrNull { it.itemId == itemId } ?: return
        val statuses = dao.getStatusesForItem(itemId)
        val hidden = HiddenItemEntity(item.itemId, item.name, item.category,
            java.time.Instant.now().toString(), gson.toJson(statuses))
        val payload = mapOf("itemId" to item.itemId, "name" to item.name, "category" to item.category,
            "statusBackupJson" to gson.toJson(statuses))
        val operation = PendingOperationEntity(UUID.randomUUID().toString(), "HIDE_ITEM", itemId,
            gson.toJson(payload), System.currentTimeMillis())
        database.withTransaction { dao.hideActiveItem(itemId, hidden, operation) }
    }

    /** Restore a hidden item and its original shelf states locally. */
    suspend fun restoreItem(itemId: String) {
        val hidden = dao.getAllHiddenItems().firstOrNull { it.itemId == itemId } ?: return
        val statuses = runCatching {
            val type = object : com.google.gson.reflect.TypeToken<List<ShelfStatusEntity>>() {}.type
            gson.fromJson<List<ShelfStatusEntity>>(hidden.statusBackupJson, type) ?: emptyList()
        }.getOrDefault(emptyList())
        val item = ItemEntity(hidden.itemId, hidden.name, hidden.category)
        val payload = mapOf("itemId" to hidden.itemId, "name" to hidden.name, "category" to hidden.category,
            "statusBackupJson" to hidden.statusBackupJson)
        val operation = PendingOperationEntity(UUID.randomUUID().toString(), "RESTORE_ITEM", itemId,
            gson.toJson(payload), System.currentTimeMillis())
        database.withTransaction { dao.restoreHiddenItem(item, statuses, itemId, operation) }
    }

    /** Saves a complete review for one location to Room and queues each row for a future manual sync. */
    suspend fun saveShelfReview(changes: List<ShelfReviewChange>) {
        if (changes.isEmpty()) return
        val now = System.currentTimeMillis()
        val statuses = changes.map {
            ShelfStatusEntity(it.itemId, it.location, it.present, ExpiryDate.toStorage(it.expiryDate))
        }
        val operations = changes.map {
            PendingOperationEntity(
                operationId = UUID.randomUUID().toString(),
                operationType = "SAVE_SHELF_REVIEW",
                entityId = it.itemId,
                payloadJson = gson.toJson(it),
                createdAt = now
            )
        }
        database.withTransaction { dao.saveShelfReview(statuses, operations) }
    }

    val lastSyncAt: Long get() = preferences.getLong("last_sync_at", 0L)

    /** Upload queued changes in order. Refresh the local snapshot only after every queued operation succeeds. */
    suspend fun syncNow(): SyncSummary {
        val pending = dao.getPendingOperations()
        if (pending.isEmpty()) {
            val snapshot = api.fetchSnapshot()
            replaceFromSnapshot(snapshot)
            preferences.edit().putLong("last_sync_at", System.currentTimeMillis()).apply()
            return SyncSummary(0, 0, lastSyncAt)
        }
        var uploaded = 0
        val failures = mutableListOf<String>()
        for (chunk in pending.chunked(40)) {
            val remote = chunk.map { RemotePendingOperation(it.operationId, it.operationType, it.entityId, it.payloadJson, it.createdAt, it.status) }
            val response = api.syncOperations(remote)
            if (!response.ok) throw IllegalStateException(response.error.ifBlank { "The server rejected the sync batch." })
            val successfulIds = response.results.filter { it.success }.map { it.operationId }
            val resultById = response.results.associateBy { it.operationId }
            if (successfulIds.isNotEmpty()) { dao.deleteOperations(successfulIds); uploaded += successfulIds.size }
            chunk.filter { it.operationId !in successfulIds }.forEach { op ->
                failures += "${op.operationType} (${op.entityId}): ${resultById[op.operationId]?.error ?: "No result returned"}"
            }
            if (failures.isNotEmpty()) break
        }
        if (failures.isNotEmpty()) return SyncSummary(uploaded, failures.size, lastSyncAt, failures.take(3))
        val snapshot = api.fetchSnapshot()
        replaceFromSnapshot(snapshot)
        preferences.edit().putLong("last_sync_at", System.currentTimeMillis()).apply()
        return SyncSummary(uploaded, 0, lastSyncAt)
    }

    private suspend fun replaceFromSnapshot(snapshot: com.groceryshelfmanager.app.data.remote.CloudSnapshot) {
        val items = snapshot.items.map { ItemEntity(it.itemId, it.name, it.category) }
        val statuses = snapshot.statuses.map { ShelfStatusEntity(it.itemId, it.location, it.present, it.expiryDate) }
        val hidden = snapshot.hiddenItems.map {
            HiddenItemEntity(it.itemId, it.name, it.category, it.hiddenAt, it.statusBackupJson.orEmpty().ifBlank { "[]" })
        }
        val locations = snapshot.locations.mapIndexed { index, name -> StorageLocationEntity(name, index) }
        database.withTransaction { dao.replaceCloudSnapshot(items, statuses, hidden, locations) }
    }


    /**
     * Explicit full restore from Google Sheets.
     * Never uploads local data and refuses to overwrite any unsynced Android changes.
     */
    suspend fun restoreFromGoogleSheets(): RestoreSummary {
        if (dao.pendingCount() > 0) {
            throw IllegalStateException(
                "There are unsynced Android changes. Sync them first, or resolve them before restoring."
            )
        }

        val snapshot = api.fetchSnapshot()
        if (snapshot.locations.isEmpty()) {
            throw IllegalStateException(
                "The cloud response contains no storage locations. Local data was not changed."
            )
        }

        val items = snapshot.items.map { ItemEntity(it.itemId, it.name, it.category) }
        val statuses = snapshot.statuses.map {
            ShelfStatusEntity(it.itemId, it.location, it.present, it.expiryDate)
        }
        val hidden = snapshot.hiddenItems.map {
            HiddenItemEntity(it.itemId, it.name, it.category, it.hiddenAt, it.statusBackupJson.orEmpty().ifBlank { "[]" })
        }
        val locations = snapshot.locations.mapIndexed { index, name ->
            StorageLocationEntity(name, index)
        }

        // The DAO checks the pending queue again inside the same Room transaction
        // that replaces the local snapshot, preventing a race with newly queued edits.
        val replaced = dao.replaceCloudSnapshotIfNoPending(items, statuses, hidden, locations)
        if (!replaced) {
            throw IllegalStateException(
                "A local change was added while restoring. No cloud data was applied; sync first and retry."
            )
        }

        val syncedAt = System.currentTimeMillis()
        preferences.edit().putLong("last_sync_at", syncedAt).apply()
        return RestoreSummary(items.size, statuses.size, hidden.size, locations.size, syncedAt)
    }

    // First-run bootstrap only. Later cloud refreshes will be coordinated with the pending queue.
    suspend fun downloadInitialData() {
        val snapshot = api.fetchSnapshot()
        val items = snapshot.items.map { ItemEntity(it.itemId, it.name, it.category) }
        val statuses = snapshot.statuses.map { ShelfStatusEntity(it.itemId, it.location, it.present, it.expiryDate) }
        val hidden = snapshot.hiddenItems.map {
            HiddenItemEntity(it.itemId, it.name, it.category, it.hiddenAt, it.statusBackupJson.orEmpty().ifBlank { "[]" })
        }
        val locations = snapshot.locations.mapIndexed { index, name -> StorageLocationEntity(name, index) }
        database.withTransaction {
            // Never overwrite a local working copy or pending edits during a later app launch.
            if (dao.pendingCount() == 0 && dao.observeItemsSnapshotEmpty()) {
                dao.replaceCloudSnapshot(items, statuses, hidden, locations)
            }
        }
    }

    private suspend fun com.groceryshelfmanager.app.data.local.GroceryDao.observeItemsSnapshotEmpty(): Boolean =
        // A count query is used instead of collecting a Flow during a transaction.
        itemCount() == 0

    private suspend fun com.groceryshelfmanager.app.data.local.GroceryDao.itemCount(): Int =
        countItems()
}

/** UI accepts dd-MM-yyyy; Room and the existing Apps Script API retain ISO yyyy-MM-dd. */
object ExpiryDate {
    private val inputFormatter = java.time.format.DateTimeFormatter.ofPattern("dd-MM-uuuu")
        .withResolverStyle(java.time.format.ResolverStyle.STRICT)
    private val storageFormatter = java.time.format.DateTimeFormatter.ISO_LOCAL_DATE

    fun toStorage(value: String): String {
        val cleaned = value.trim()
        if (cleaned.isBlank()) return ""
        val date = runCatching { java.time.LocalDate.parse(cleaned, inputFormatter) }
            .recoverCatching { java.time.LocalDate.parse(cleaned, storageFormatter) }
            .getOrElse { throw IllegalArgumentException("Use dd-MM-yyyy format for expiry dates (example: 31-12-2026).") }
        return date.format(storageFormatter)
    }

    fun toDisplay(value: String): String {
        if (value.isBlank()) return ""
        val date = runCatching { java.time.LocalDate.parse(value, storageFormatter) }
            .recoverCatching { java.time.LocalDate.parse(value, inputFormatter) }
            .getOrNull() ?: return value
        return date.format(inputFormatter)
    }
}

data class AddItemsResult(val added: Int, val skipped: Int)
data class SyncSummary(val uploaded: Int, val failed: Int, val lastSyncAt: Long, val errors: List<String> = emptyList())

data class ShelfReviewChange(
    val itemId: String,
    val location: String,
    val present: Boolean,
    val expiryDate: String
)

data class DashboardData(
    val itemCount: Int = 0,
    val presentStatusCount: Int = 0,
    val statuses: List<ShelfStatusEntity> = emptyList(),
    val locationCount: Int = 0,
    val pendingCount: Int = 0
)

data class RestoreSummary(val activeItems: Int, val shelfStatuses: Int, val hiddenItems: Int, val locations: Int, val restoredAt: Long)
