package com.groceryshelfmanager.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.DatabaseConfiguration;
import androidx.room.InvalidationTracker;
import androidx.room.RoomDatabase;
import androidx.room.RoomOpenHelper;
import androidx.room.migration.AutoMigrationSpec;
import androidx.room.migration.Migration;
import androidx.room.util.DBUtil;
import androidx.room.util.TableInfo;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.processing.Generated;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class GroceryDatabase_Impl extends GroceryDatabase {
  private volatile GroceryDao _groceryDao;

  @Override
  @NonNull
  protected SupportSQLiteOpenHelper createOpenHelper(@NonNull final DatabaseConfiguration config) {
    final SupportSQLiteOpenHelper.Callback _openCallback = new RoomOpenHelper(config, new RoomOpenHelper.Delegate(2) {
      @Override
      public void createAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `items` (`itemId` TEXT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`itemId`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `shelf_status` (`itemId` TEXT NOT NULL, `location` TEXT NOT NULL, `present` INTEGER NOT NULL, `expiryDate` TEXT NOT NULL, PRIMARY KEY(`itemId`, `location`))");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_shelf_status_location` ON `shelf_status` (`location`)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `hidden_items` (`itemId` TEXT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `hiddenAt` TEXT NOT NULL, `statusBackupJson` TEXT NOT NULL, PRIMARY KEY(`itemId`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `storage_locations` (`name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `pending_operations` (`operationId` TEXT NOT NULL, `operationType` TEXT NOT NULL, `entityId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, PRIMARY KEY(`operationId`))");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_operations_status` ON `pending_operations` (`status`)");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_operations_createdAt` ON `pending_operations` (`createdAt`)");
        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)");
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '0e15aa916088828b3ad3b5e943c92be6')");
      }

      @Override
      public void dropAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS `items`");
        db.execSQL("DROP TABLE IF EXISTS `shelf_status`");
        db.execSQL("DROP TABLE IF EXISTS `hidden_items`");
        db.execSQL("DROP TABLE IF EXISTS `storage_locations`");
        db.execSQL("DROP TABLE IF EXISTS `pending_operations`");
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onDestructiveMigration(db);
          }
        }
      }

      @Override
      public void onCreate(@NonNull final SupportSQLiteDatabase db) {
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onCreate(db);
          }
        }
      }

      @Override
      public void onOpen(@NonNull final SupportSQLiteDatabase db) {
        mDatabase = db;
        internalInitInvalidationTracker(db);
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onOpen(db);
          }
        }
      }

      @Override
      public void onPreMigrate(@NonNull final SupportSQLiteDatabase db) {
        DBUtil.dropFtsSyncTriggers(db);
      }

      @Override
      public void onPostMigrate(@NonNull final SupportSQLiteDatabase db) {
      }

      @Override
      @NonNull
      public RoomOpenHelper.ValidationResult onValidateSchema(
          @NonNull final SupportSQLiteDatabase db) {
        final HashMap<String, TableInfo.Column> _columnsItems = new HashMap<String, TableInfo.Column>(3);
        _columnsItems.put("itemId", new TableInfo.Column("itemId", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsItems.put("name", new TableInfo.Column("name", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsItems.put("category", new TableInfo.Column("category", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysItems = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesItems = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoItems = new TableInfo("items", _columnsItems, _foreignKeysItems, _indicesItems);
        final TableInfo _existingItems = TableInfo.read(db, "items");
        if (!_infoItems.equals(_existingItems)) {
          return new RoomOpenHelper.ValidationResult(false, "items(com.groceryshelfmanager.app.data.local.ItemEntity).\n"
                  + " Expected:\n" + _infoItems + "\n"
                  + " Found:\n" + _existingItems);
        }
        final HashMap<String, TableInfo.Column> _columnsShelfStatus = new HashMap<String, TableInfo.Column>(4);
        _columnsShelfStatus.put("itemId", new TableInfo.Column("itemId", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsShelfStatus.put("location", new TableInfo.Column("location", "TEXT", true, 2, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsShelfStatus.put("present", new TableInfo.Column("present", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsShelfStatus.put("expiryDate", new TableInfo.Column("expiryDate", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysShelfStatus = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesShelfStatus = new HashSet<TableInfo.Index>(1);
        _indicesShelfStatus.add(new TableInfo.Index("index_shelf_status_location", false, Arrays.asList("location"), Arrays.asList("ASC")));
        final TableInfo _infoShelfStatus = new TableInfo("shelf_status", _columnsShelfStatus, _foreignKeysShelfStatus, _indicesShelfStatus);
        final TableInfo _existingShelfStatus = TableInfo.read(db, "shelf_status");
        if (!_infoShelfStatus.equals(_existingShelfStatus)) {
          return new RoomOpenHelper.ValidationResult(false, "shelf_status(com.groceryshelfmanager.app.data.local.ShelfStatusEntity).\n"
                  + " Expected:\n" + _infoShelfStatus + "\n"
                  + " Found:\n" + _existingShelfStatus);
        }
        final HashMap<String, TableInfo.Column> _columnsHiddenItems = new HashMap<String, TableInfo.Column>(5);
        _columnsHiddenItems.put("itemId", new TableInfo.Column("itemId", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsHiddenItems.put("name", new TableInfo.Column("name", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsHiddenItems.put("category", new TableInfo.Column("category", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsHiddenItems.put("hiddenAt", new TableInfo.Column("hiddenAt", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsHiddenItems.put("statusBackupJson", new TableInfo.Column("statusBackupJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysHiddenItems = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesHiddenItems = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoHiddenItems = new TableInfo("hidden_items", _columnsHiddenItems, _foreignKeysHiddenItems, _indicesHiddenItems);
        final TableInfo _existingHiddenItems = TableInfo.read(db, "hidden_items");
        if (!_infoHiddenItems.equals(_existingHiddenItems)) {
          return new RoomOpenHelper.ValidationResult(false, "hidden_items(com.groceryshelfmanager.app.data.local.HiddenItemEntity).\n"
                  + " Expected:\n" + _infoHiddenItems + "\n"
                  + " Found:\n" + _existingHiddenItems);
        }
        final HashMap<String, TableInfo.Column> _columnsStorageLocations = new HashMap<String, TableInfo.Column>(2);
        _columnsStorageLocations.put("name", new TableInfo.Column("name", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsStorageLocations.put("sortOrder", new TableInfo.Column("sortOrder", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysStorageLocations = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesStorageLocations = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoStorageLocations = new TableInfo("storage_locations", _columnsStorageLocations, _foreignKeysStorageLocations, _indicesStorageLocations);
        final TableInfo _existingStorageLocations = TableInfo.read(db, "storage_locations");
        if (!_infoStorageLocations.equals(_existingStorageLocations)) {
          return new RoomOpenHelper.ValidationResult(false, "storage_locations(com.groceryshelfmanager.app.data.local.StorageLocationEntity).\n"
                  + " Expected:\n" + _infoStorageLocations + "\n"
                  + " Found:\n" + _existingStorageLocations);
        }
        final HashMap<String, TableInfo.Column> _columnsPendingOperations = new HashMap<String, TableInfo.Column>(6);
        _columnsPendingOperations.put("operationId", new TableInfo.Column("operationId", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPendingOperations.put("operationType", new TableInfo.Column("operationType", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPendingOperations.put("entityId", new TableInfo.Column("entityId", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPendingOperations.put("payloadJson", new TableInfo.Column("payloadJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPendingOperations.put("createdAt", new TableInfo.Column("createdAt", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPendingOperations.put("status", new TableInfo.Column("status", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysPendingOperations = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesPendingOperations = new HashSet<TableInfo.Index>(2);
        _indicesPendingOperations.add(new TableInfo.Index("index_pending_operations_status", false, Arrays.asList("status"), Arrays.asList("ASC")));
        _indicesPendingOperations.add(new TableInfo.Index("index_pending_operations_createdAt", false, Arrays.asList("createdAt"), Arrays.asList("ASC")));
        final TableInfo _infoPendingOperations = new TableInfo("pending_operations", _columnsPendingOperations, _foreignKeysPendingOperations, _indicesPendingOperations);
        final TableInfo _existingPendingOperations = TableInfo.read(db, "pending_operations");
        if (!_infoPendingOperations.equals(_existingPendingOperations)) {
          return new RoomOpenHelper.ValidationResult(false, "pending_operations(com.groceryshelfmanager.app.data.local.PendingOperationEntity).\n"
                  + " Expected:\n" + _infoPendingOperations + "\n"
                  + " Found:\n" + _existingPendingOperations);
        }
        return new RoomOpenHelper.ValidationResult(true, null);
      }
    }, "0e15aa916088828b3ad3b5e943c92be6", "6678652ab4ddb6210affb4759f36a2b1");
    final SupportSQLiteOpenHelper.Configuration _sqliteConfig = SupportSQLiteOpenHelper.Configuration.builder(config.context).name(config.name).callback(_openCallback).build();
    final SupportSQLiteOpenHelper _helper = config.sqliteOpenHelperFactory.create(_sqliteConfig);
    return _helper;
  }

  @Override
  @NonNull
  protected InvalidationTracker createInvalidationTracker() {
    final HashMap<String, String> _shadowTablesMap = new HashMap<String, String>(0);
    final HashMap<String, Set<String>> _viewTables = new HashMap<String, Set<String>>(0);
    return new InvalidationTracker(this, _shadowTablesMap, _viewTables, "items","shelf_status","hidden_items","storage_locations","pending_operations");
  }

  @Override
  public void clearAllTables() {
    super.assertNotMainThread();
    final SupportSQLiteDatabase _db = super.getOpenHelper().getWritableDatabase();
    try {
      super.beginTransaction();
      _db.execSQL("DELETE FROM `items`");
      _db.execSQL("DELETE FROM `shelf_status`");
      _db.execSQL("DELETE FROM `hidden_items`");
      _db.execSQL("DELETE FROM `storage_locations`");
      _db.execSQL("DELETE FROM `pending_operations`");
      super.setTransactionSuccessful();
    } finally {
      super.endTransaction();
      _db.query("PRAGMA wal_checkpoint(FULL)").close();
      if (!_db.inTransaction()) {
        _db.execSQL("VACUUM");
      }
    }
  }

  @Override
  @NonNull
  protected Map<Class<?>, List<Class<?>>> getRequiredTypeConverters() {
    final HashMap<Class<?>, List<Class<?>>> _typeConvertersMap = new HashMap<Class<?>, List<Class<?>>>();
    _typeConvertersMap.put(GroceryDao.class, GroceryDao_Impl.getRequiredConverters());
    return _typeConvertersMap;
  }

  @Override
  @NonNull
  public Set<Class<? extends AutoMigrationSpec>> getRequiredAutoMigrationSpecs() {
    final HashSet<Class<? extends AutoMigrationSpec>> _autoMigrationSpecsSet = new HashSet<Class<? extends AutoMigrationSpec>>();
    return _autoMigrationSpecsSet;
  }

  @Override
  @NonNull
  public List<Migration> getAutoMigrations(
      @NonNull final Map<Class<? extends AutoMigrationSpec>, AutoMigrationSpec> autoMigrationSpecs) {
    final List<Migration> _autoMigrations = new ArrayList<Migration>();
    return _autoMigrations;
  }

  @Override
  public GroceryDao groceryDao() {
    if (_groceryDao != null) {
      return _groceryDao;
    } else {
      synchronized(this) {
        if(_groceryDao == null) {
          _groceryDao = new GroceryDao_Impl(this);
        }
        return _groceryDao;
      }
    }
  }
}
