package com.groceryshelfmanager.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class GroceryDao {
    @Query("SELECT * FROM items ORDER BY name COLLATE NOCASE") abstract fun observeItems(): Flow<List<ItemEntity>>
    @Query("SELECT * FROM shelf_status ORDER BY location, itemId") abstract fun observeStatuses(): Flow<List<ShelfStatusEntity>>
    @Query("SELECT * FROM hidden_items ORDER BY name COLLATE NOCASE") abstract fun observeHiddenItems(): Flow<List<HiddenItemEntity>>
    @Query("SELECT * FROM storage_locations ORDER BY sortOrder") abstract fun observeLocations(): Flow<List<StorageLocationEntity>>
    @Query("SELECT * FROM pending_operations WHERE status = 'PENDING' ORDER BY createdAt") abstract fun observePending(): Flow<List<PendingOperationEntity>>
    @Query("SELECT COUNT(*) FROM pending_operations WHERE status = 'PENDING'") abstract suspend fun pendingCount(): Int
    @Query("SELECT COUNT(*) FROM items") abstract suspend fun countItems(): Int
    @Query("SELECT * FROM pending_operations WHERE status = 'PENDING' ORDER BY createdAt, operationId") abstract suspend fun getPendingOperations(): List<PendingOperationEntity>
    @Query("DELETE FROM pending_operations WHERE operationId IN (:ids)") abstract suspend fun deleteOperations(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertItems(rows: List<ItemEntity>)
    @Query("SELECT * FROM items") abstract suspend fun getAllItems(): List<ItemEntity>
    @Query("SELECT * FROM shelf_status WHERE itemId = :itemId") abstract suspend fun getStatusesForItem(itemId: String): List<ShelfStatusEntity>
    @Query("DELETE FROM items WHERE itemId = :itemId") abstract suspend fun deleteItem(itemId: String)
    @Query("DELETE FROM shelf_status WHERE itemId = :itemId") abstract suspend fun deleteStatusesForItem(itemId: String)
    @Query("DELETE FROM hidden_items WHERE itemId = :itemId") abstract suspend fun deleteHiddenItem(itemId: String)
    @Query("SELECT * FROM hidden_items") abstract suspend fun getAllHiddenItems(): List<HiddenItemEntity>
    @Query("SELECT * FROM storage_locations ORDER BY sortOrder") abstract suspend fun getAllLocations(): List<StorageLocationEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertStatuses(rows: List<ShelfStatusEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertHidden(rows: List<HiddenItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertLocations(rows: List<StorageLocationEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertOperation(row: PendingOperationEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertOperations(rows: List<PendingOperationEntity>)

    @Transaction
    open suspend fun addItemsWithStatuses(items: List<ItemEntity>, statuses: List<ShelfStatusEntity>, operations: List<PendingOperationEntity>) {
        insertItems(items)
        insertStatuses(statuses)
        insertOperations(operations)
    }

    @Transaction
    open suspend fun saveShelfReview(statusRows: List<ShelfStatusEntity>, operations: List<PendingOperationEntity>) {
        insertStatuses(statusRows)
        insertOperations(operations)
    }

    @Query("DELETE FROM items") abstract suspend fun clearItems()
    @Query("DELETE FROM shelf_status") abstract suspend fun clearStatuses()
    @Query("DELETE FROM hidden_items") abstract suspend fun clearHidden()
    @Query("DELETE FROM storage_locations") abstract suspend fun clearLocations()

    @Transaction
    open suspend fun hideActiveItem(itemId: String, hidden: HiddenItemEntity, operation: PendingOperationEntity) {
        insertHidden(listOf(hidden))
        deleteItem(itemId)
        deleteStatusesForItem(itemId)
        insertOperation(operation)
    }

    @Transaction
    open suspend fun restoreHiddenItem(item: ItemEntity, statuses: List<ShelfStatusEntity>, itemId: String, operation: PendingOperationEntity) {
        insertItems(listOf(item))
        if (statuses.isNotEmpty()) insertStatuses(statuses)
        deleteHiddenItem(itemId)
        insertOperation(operation)
    }

    @Transaction
    open suspend fun replaceCloudSnapshot(
        items: List<ItemEntity>, statuses: List<ShelfStatusEntity>,
        hidden: List<HiddenItemEntity>, locations: List<StorageLocationEntity>
    ) {
        clearItems(); clearStatuses(); clearHidden(); clearLocations()
        insertItems(items); insertStatuses(statuses); insertHidden(hidden); insertLocations(locations)
    }

    /** Full restore is allowed only when there are no unsynced local operations. */
    @Transaction
    open suspend fun replaceCloudSnapshotIfNoPending(
        items: List<ItemEntity>, statuses: List<ShelfStatusEntity>,
        hidden: List<HiddenItemEntity>, locations: List<StorageLocationEntity>
    ): Boolean {
        if (pendingCount() > 0) return false
        clearItems(); clearStatuses(); clearHidden(); clearLocations()
        insertItems(items); insertStatuses(statuses); insertHidden(hidden); insertLocations(locations)
        return true
    }
}
