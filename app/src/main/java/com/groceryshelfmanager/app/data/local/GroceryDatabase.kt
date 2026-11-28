package com.groceryshelfmanager.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ItemEntity::class, ShelfStatusEntity::class, HiddenItemEntity::class, StorageLocationEntity::class, PendingOperationEntity::class],
    version = 2,
    exportSchema = false
)
abstract class GroceryDatabase : RoomDatabase() {
    abstract fun groceryDao(): GroceryDao
}
