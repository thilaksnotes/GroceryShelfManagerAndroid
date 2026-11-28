package com.groceryshelfmanager.app

import android.app.Application
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.groceryshelfmanager.app.data.AppsScriptApi
import com.groceryshelfmanager.app.data.GroceryRepository
import com.groceryshelfmanager.app.data.local.GroceryDatabase

class GroceryApplication : Application() {
    lateinit var repository: GroceryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE hidden_items ADD COLUMN statusBackupJson TEXT NOT NULL DEFAULT '[]'")
            }
        }
        val database = Room.databaseBuilder(this, GroceryDatabase::class.java, "grocery-shelf-manager.db")
            .addMigrations(migration1To2)
            .build()
        repository = GroceryRepository(database, AppsScriptApi(BuildConfig.APPS_SCRIPT_URL), applicationContext)
    }
}
