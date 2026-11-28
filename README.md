# Grocery Shelf Manager – Android App

An offline-first Android inventory app for tracking groceries across household storage locations (racks and fridge). The app uses a local Room database for day-to-day work and an existing Google Apps Script web app connected to Google Sheets for manual cloud synchronization.

## Contents

- [Overview](#overview)
- [Technology stack](#technology-stack)
- [Project structure](#project-structure)
- [Build and run](#build-and-run)
- [Backend configuration](#backend-configuration)
- [Features and workflows](#features-and-workflows)
- [Local data model](#local-data-model)
- [Google Sheets integration](#google-sheets-integration)
- [Synchronization behaviour](#synchronization-behaviour)
- [Expiry date handling](#expiry-date-handling)
- [App branding](#app-branding)
- [Troubleshooting](#troubleshooting)
- [Data safety and operational notes](#data-safety-and-operational-notes)

## Overview

Grocery Shelf Manager helps maintain a household grocery list and record where items are stored. It is designed around a simple workflow:

1. Maintain the master list of grocery items.
2. Assign an item to a storage location and optionally record its expiry date.
3. Review items currently present in each location.
4. Identify items that need restocking or are approaching/past expiry.
5. Synchronize local changes with the existing Google Sheets backend when required.

The Android app is a separate client. It does not replace the existing GitHub Pages web app or Google Sheets workbook.

## Technology stack

| Area | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 |
| Local database | Room |
| Async work | Kotlin Coroutines and Flow |
| HTTP client | OkHttp 4.12.0 |
| JSON serialization | Gson 2.11.0 |
| Android Gradle Plugin | 8.7.3 |
| Kotlin | 2.0.21 |
| Gradle wrapper target | 8.13 |
| Java toolchain | JDK 17 |
| compileSdk | 35 |
| minSdk | 26 |
| targetSdk | 35 |

## Project structure

Important source locations:

```text
GroceryShelfManagerAndroid/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/groceryshelfmanager/app/
│       │   ├── MainActivity.kt
│       │   ├── GroceryApplication.kt
│       │   └── data/
│       │       ├── AppsScriptApi.kt
│       │       ├── GroceryRepository.kt
│       │       ├── local/
│       │       │   ├── Entities.kt
│       │       │   ├── GroceryDao.kt
│       │       │   └── GroceryDatabase.kt
│       │       └── remote/
│       │           └── ApiModels.kt
│       └── res/
│           ├── drawable-nodpi/app_logo.png
│           └── mipmap-*/ic_launcher*.png
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

### Main components

- **MainActivity / GroceryHome:** Compose screens, navigation tabs, search, item cards, expiry watch and sync action.
- **GroceryViewModel:** UI state and calls into the repository.
- **GroceryRepository:** Business logic, Room transactions, pending-operation queue, cloud refresh and sync orchestration.
- **GroceryDao:** Room queries and transactional database operations.
- **AppsScriptApi:** HTTP communication with the Apps Script `/exec` endpoint.
- **Entities:** Local Room table definitions.
- **ApiModels:** Data structures used to parse the cloud snapshot and sync response.

## Build and run

### Requirements

- Android Studio compatible with AGP 8.7.3.
- JDK 17 configured as the Gradle JDK.
- Android SDK Platform 35.
- An Android device or emulator running Android 8.0 (API 26) or later.

### Open the project

1. Extract the project ZIP.
2. Open the `GroceryShelfManagerAndroid` folder in Android Studio.
3. Set **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** to JDK 17.
4. Allow Gradle sync to complete.
5. Connect an Android device or start an emulator.
6. Select **Run**.

If the project ZIP does not contain `gradlew` and `gradlew.bat`, open it in Android Studio and allow Android Studio to import/sync the Gradle project; do not create a second project and copy source folders over it.

### Build from command line

Where the Gradle wrapper is present:

```bash
./gradlew assembleDebug
```

On Windows:

```bat
gradlew.bat assembleDebug
```

The debug APK is normally generated under:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Backend configuration

The Apps Script web app URL is configured in:

```text
app/build.gradle.kts
```

Look for:

```kotlin
buildConfigField(
    "String",
    "APPS_SCRIPT_URL",
    "\"https://script.google.com/macros/s/YOUR_DEPLOYMENT_ID/exec\""
)
```

Use the deployed web app URL ending in `/exec`. The URL must refer to the deployment containing the required read and Android sync actions.

The application reads this value through `BuildConfig.APPS_SCRIPT_URL` and passes it to `AppsScriptApi` from `GroceryApplication`.

### Apps Script deployment reminders

- Save the Apps Script project.
- Deploy a new version of the existing web app deployment after backend changes.
- Verify the Android app's deployment ID matches the active Apps Script deployment ID.
- Keep the existing spreadsheet and Script Properties intact.
- Do **not** run an Apps Script `setup()` function as part of normal Android installation or sync.

The Android app does not include Google account sign-in in this implementation. Access is controlled by the existing Apps Script web app deployment settings.

## Features and workflows

### Update Shelves

The Update Shelves screen supports:

- Searching the active master list.
- Selecting a storage location for an item.
- Entering an expiry date manually in `dd-MM-yyyy` format.
- Selecting an expiry date with the Android date picker.
- Saving shelf changes locally before synchronization.

Shelf status is represented per item and per location. A status row contains the item ID, location, present flag and expiry date.

### Present Items

Shows items whose local shelf status is marked present. Users can search and filter by location.

### Master List

Supports adding multiple grocery items in one operation. New items are added to the local database and corresponding pending operations are queued for the next sync.

### Restock & Hide

Items absent from all storage locations can be identified for restocking. Hide and restore operations are stored locally and queued for cloud synchronization. Hiding an item retains a JSON backup of its shelf status so the item can be restored with its previous shelf details.

### Expiry Watch

The compact Expiry Watch section shows:

- Up to 3 most overdue items (ordered by days overdue).
- Up to 3 items expiring within the next 30 days (soonest first).
- The last successful sync time.
- A Sync Now action.

Only statuses marked present with a valid expiry date are included.

## Local data model

The Room database uses the following tables.

| Table | Purpose | Important fields |
|---|---|---|
| `items` | Active master list | `itemId`, `name`, `category` |
| `shelf_status` | Presence and expiry per location | `itemId`, `location`, `present`, `expiryDate` |
| `hidden_items` | Hidden items and restoration backup | `itemId`, `name`, `category`, `hiddenAt`, `statusBackupJson` |
| `storage_locations` | Available racks / fridge | `name`, `sortOrder` |
| `pending_operations` | Offline changes awaiting sync | `operationId`, `operationType`, `entityId`, `payloadJson`, `createdAt`, `status` |

The `shelf_status` table uses a composite primary key consisting of `itemId` and `location`.

## Google Sheets integration

The Android app consumes the existing Apps Script web app. The repository's initial download uses the read action and maps the returned snapshot into Room entities.

The cloud snapshot contains:

- Storage locations.
- Active master-list items.
- Shelf statuses.
- Hidden items.
- A server-provided current date.

Android sync operations currently include:

- `ADD_ITEM`
- `SAVE_SHELF_REVIEW`
- `HIDE_ITEM`
- `RESTORE_ITEM`

The Apps Script sync handler should return an operation result for each submitted operation. A successful operation is removed from the local pending queue; failed operations remain queued.

## Synchronization behaviour

Synchronization is user-initiated through **Sync Now**.

### When there are no pending Android changes

1. Android requests the latest cloud snapshot.
2. The repository maps the response to Room entities.
3. The local Room snapshot is replaced in a database transaction.
4. The last successful sync time is updated.

This is a cloud-to-device refresh. It allows changes made through the web app or directly in the Google Sheet to appear in Android.

### When pending Android changes exist

1. Android reads pending operations from Room in queue order.
2. Operations are sent in batches of up to 40.
3. The Apps Script response is checked operation by operation.
4. Successfully acknowledged operation IDs are deleted from the pending queue.
5. Failed operations remain pending.
6. If all operations succeed, Android downloads the latest cloud snapshot and replaces the local snapshot.
7. The last successful sync time is updated.

If any operation fails, the repository stops before replacing the local snapshot. This protects remaining local pending changes from being overwritten by a cloud refresh.

### Conflict policy and caution

The intended user workflow is manual sync with Android changes uploaded before the subsequent cloud refresh. The app does not implement a general-purpose, timestamp-based three-way merge or field-level conflict resolver.

The Apps Script endpoint must preserve unrelated item/location rows when processing a shelf update. A shelf review should target the specific `itemId + location` record; it must not reset other locations for that item.

If the same item/location is independently edited in both clients before sync, the backend's update semantics determine the winner. Back up the spreadsheet before deploying backend sync changes or running a large first sync.

## Expiry date handling

- User-facing format: `dd-MM-yyyy`, for example `31-12-2026`.
- Local Room / cloud storage format: ISO `yyyy-MM-dd`, for example `2026-12-31`.
- `ExpiryDate.toStorage()` validates and converts display dates to ISO.
- `ExpiryDate.toDisplay()` converts ISO dates for display.
- Empty expiry dates are allowed.

The expiry watch uses the device's current local date to calculate overdue and upcoming days.

## App branding

The app uses a minimal grocery-storage shelf mark with pantry containers, produce and a fridge symbol. The artwork is used in the app header and as the Android launcher icon.

Assets:

- `app/src/main/res/drawable-nodpi/app_logo.png`
- `app/src/main/res/mipmap-mdpi/ic_launcher.png`
- `app/src/main/res/mipmap-hdpi/ic_launcher.png`
- `app/src/main/res/mipmap-xhdpi/ic_launcher.png`
- `app/src/main/res/mipmap-xxhdpi/ic_launcher.png`
- `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png`

The application manifest references `@mipmap/ic_launcher` and `@mipmap/ic_launcher_round`.

## Troubleshooting

### Sync times out

- Confirm the device has internet access.
- Confirm the Apps Script URL in `app/build.gradle.kts` is the active `/exec` deployment URL.
- Check Apps Script **Executions** for slow or failed requests.
- Large pending queues should be processed in bounded batches. Do not repeatedly tap Sync Now while a request is in progress.

### Unknown API action

The deployed Apps Script version may not contain the requested action, or the app may point to another deployment. Check `doPost(e)` and redeploy a new version.

### Some operations remain pending

The sync response reports per-operation errors. Correct the underlying validation or backend issue and retry. Do not delete the pending queue as a workaround.

### Cloud changes do not appear in Android

If there are no pending local operations, Sync Now should fetch and replace the local snapshot. If pending operations exist and any fail, the repository deliberately does not replace the snapshot; resolve the failed operations and sync again.

### Expiry date rejected

Enter a valid date in `dd-MM-yyyy` format, such as `05-01-2027`. Invalid calendar dates (for example `31-02-2027`) are rejected.

## Data safety and operational notes

- The Room database is the Android app's working copy.
- Pending operations are stored locally until acknowledged by Apps Script.
- Do not clear app storage or uninstall the app while important pending changes remain.
- Do not run Apps Script setup routines against the existing spreadsheet.
- Back up the Google Sheet before backend changes or large synchronization attempts.
- When changing Kotlin files, use incremental patches and preserve the existing database and configuration.
- The app currently uses the existing Apps Script deployment; Google sign-in and per-user authorization are not part of this source baseline.

## Version notes

This README describes the Android source baseline supplied for the current update and the Expiry Watch / logo enhancement. Update this document when database schema, API actions, sync conflict rules, or build tool versions change.
