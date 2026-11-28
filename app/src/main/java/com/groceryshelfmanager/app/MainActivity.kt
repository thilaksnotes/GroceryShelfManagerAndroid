package com.groceryshelfmanager.app

import android.os.Bundle
import android.app.DatePickerDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import com.groceryshelfmanager.app.data.DashboardData
import com.groceryshelfmanager.app.data.GroceryRepository
import com.groceryshelfmanager.app.data.ExpiryDate
import com.groceryshelfmanager.app.data.ShelfReviewChange
import com.groceryshelfmanager.app.data.local.HiddenItemEntity
import com.groceryshelfmanager.app.data.local.ItemEntity
import com.groceryshelfmanager.app.data.local.ShelfStatusEntity
import com.groceryshelfmanager.app.data.local.StorageLocationEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


private object GroceryPalette {
    val appBackground = Color(0xFFF7F8F5)
    val ink = Color(0xFF26332D)
    val mutedInk = Color(0xFF66736C)
    val green = Color(0xFF477A5A)
    val greenSoft = Color(0xFFEAF3E9)
    val mint = Color(0xFFF0F7F0)
    val blueSoft = Color(0xFFEAF2F8)
    val blueTile = Color(0xFFF3F7FA)
    val lavenderSoft = Color(0xFFF0ECF8)
    val lavenderTile = Color(0xFFF7F4FB)
    val amberSoft = Color(0xFFFFF2DD)
    val amberTile = Color(0xFFFFF8EC)
    val roseSoft = Color(0xFFF9E9E7)
    val roseTile = Color(0xFFFFF3F1)
    val neutralTile = Color(0xFFFFFFFF)
}

private val GroceryColorScheme = lightColorScheme(
    primary = Color(0xFF477A5A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEBDD),
    onPrimaryContainer = Color(0xFF1D3927),
    secondary = Color(0xFF667C70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5EEE7),
    onSecondaryContainer = Color(0xFF263B2E),
    tertiary = Color(0xFF78649B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFECE4F7),
    onTertiaryContainer = Color(0xFF33264B),
    background = Color(0xFFF7F8F5),
    onBackground = Color(0xFF26332D),
    surface = Color(0xFFFCFDFC),
    onSurface = Color(0xFF26332D),
    surfaceVariant = Color(0xFFEEF2EE),
    onSurfaceVariant = Color(0xFF66736C),
    outline = Color(0xFF87958B),
    error = Color(0xFFB64D45),
    errorContainer = Color(0xFFF9E2DF),
    onErrorContainer = Color(0xFF5C211D)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = (application as GroceryApplication).repository
        setContent {
            val vm: GroceryViewModel = viewModel(factory = GroceryViewModel.Factory(repo))
            MaterialTheme(colorScheme = GroceryColorScheme) { Surface(Modifier.fillMaxSize(), color = GroceryPalette.appBackground) { GroceryHome(vm) } }
        }
    }
}

class GroceryViewModel(private val repository: GroceryRepository) : ViewModel() {
    val dashboard = repository.dashboardData.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardData())
    val shelfData = combine(repository.dao.observeItems(), repository.dao.observeStatuses(), repository.dao.observeLocations(), repository.dao.observeHiddenItems()) { items, statuses, locations, hidden ->
        ShelfScreenData(items, statuses, locations, hidden)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShelfScreenData())

    var message by mutableStateOf("Preparing local grocery database…")
        private set
    var loading by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var syncing by mutableStateOf(false)
        private set
    var lastSyncAt by mutableLongStateOf(repository.lastSyncAt)
        private set

    init { refreshInitialData() }

    fun syncNow() {
        if (syncing || loading || saving) return
        viewModelScope.launch {
            syncing = true
            try {
                val result = repository.syncNow()
                lastSyncAt = result.lastSyncAt
                message = when {
                    result.failed > 0 ->
                        "${result.uploaded} change(s) synced; ${result.failed} remain pending. " +
                            result.errors.joinToString(" | ")
                    result.uploaded == 0 ->
                        "No Android changes were pending. Latest Google Sheets data downloaded."
                    else ->
                        "${result.uploaded} change(s) synced. Latest Google Sheets data downloaded."
                }
            } catch (e: Exception) {
                message = "Sync failed. Your local changes remain safe and pending: ${e.message ?: "Unknown error"}"
            } finally {
                syncing = false
            }
        }
    }

    fun restoreFromCloud() {
        if (syncing || loading || saving) return
        viewModelScope.launch {
            syncing = true
            try {
                val result = repository.restoreFromGoogleSheets()
                lastSyncAt = result.restoredAt
                message = "Restore complete: ${result.activeItems} active items, ${result.hiddenItems} hidden items and ${result.locations} locations downloaded."
            } catch (e: Exception) {
                message = "Restore failed. Local data was not intentionally cleared: ${e.message ?: "Unknown error"}"
            } finally {
                syncing = false
            }
        }
    }

    fun refreshInitialData() {
        if (loading) return
        viewModelScope.launch {
            loading = true
            message = "Checking for the initial cloud download…"
            try {
                repository.downloadInitialData()
                message = "Local database is ready. Changes stay on this device until you sync."
            } catch (e: Exception) {
                message = "Offline or unable to reach Google Sheets. The app will continue with data stored on this device."
            } finally { loading = false }
        }
    }

    fun saveReview(changes: List<ShelfReviewChange>) {
        if (saving || changes.isEmpty()) return
        viewModelScope.launch {
            saving = true
            try {
                repository.saveShelfReview(changes)
                message = "${changes.size} shelf update(s) saved locally. Use Sync Now to send them to Google Sheets."
            } catch (e: Exception) {
                message = "Could not save the shelf review: ${e.message ?: "Unknown error"}"
            } finally { saving = false }
        }
    }

    fun addItems(rows: List<NewMasterItem>, onComplete: (Int) -> Unit) {
        if (saving) return
        viewModelScope.launch {
            saving = true
            try {
                val result = repository.addItems(rows)
                message = if (result.added > 0) "${result.added} item(s) added to the local master list. ${result.skipped} skipped." else "No new items added. Check for blank or duplicate names."
                onComplete(result.added)
            } catch (e: Exception) {
                message = "Could not add items: ${e.message ?: "Unknown error"}"
            } finally { saving = false }
        }
    }

    fun hideItem(itemId: String) {
        if (saving) return
        viewModelScope.launch {
            saving = true
            try { repository.hideItem(itemId); message = "Item moved to Hide List. It can be restored later." }
            catch (e: Exception) { message = "Could not hide item: ${e.message ?: "Unknown error"}" }
            finally { saving = false }
        }
    }

    fun restoreItem(itemId: String) {
        if (saving) return
        viewModelScope.launch {
            saving = true
            try { repository.restoreItem(itemId); message = "Item restored to Master List with its saved shelf details." }
            catch (e: Exception) { message = "Could not restore item: ${e.message ?: "Unknown error"}" }
            finally { saving = false }
        }
    }

    class Factory(private val repository: GroceryRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = GroceryViewModel(repository) as T
    }
}

data class NewMasterItem(val name: String = "", val location: String = "", val expiryDate: String = "")

data class ShelfScreenData(
    val items: List<ItemEntity> = emptyList(),
    val statuses: List<ShelfStatusEntity> = emptyList(),
    val locations: List<StorageLocationEntity> = emptyList(),
    val hiddenItems: List<HiddenItemEntity> = emptyList()
)

private data class ShelfDraft(val location: String, val expiryDate: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroceryHome(vm: GroceryViewModel) {
    val dashboard by vm.dashboard.collectAsState()
    val data by vm.shelfData.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showRestoreConfirmation by remember { mutableStateOf(false) }
    var expiryWatchExpanded by remember { mutableStateOf(true) }
    var shelfSearch by remember { mutableStateOf("") }
    var presentSearch by remember { mutableStateOf("") }
    var presentLocation by remember { mutableStateOf("All locations") }
    var presentLocationMenuExpanded by remember { mutableStateOf(false) }
    val newItemRows = remember { mutableStateListOf(NewMasterItem()) }
    var masterSearch by remember { mutableStateOf("") }
    var expandedMasterRow by remember { mutableIntStateOf(-1) }
    val drafts = remember { mutableStateMapOf<String, ShelfDraft>() }

    LaunchedEffect(data.locations) {
        if (data.locations.isNotEmpty()) {
            newItemRows.indices.forEach { index ->
                if (newItemRows[index].location.isBlank()) {
                    newItemRows[index] = newItemRows[index].copy(location = data.locations.first().name)
                }
            }
        }
    }
    LaunchedEffect(data.items, data.statuses, data.locations) {
        drafts.clear()
        data.items.forEach { item ->
            val presentStatus = data.statuses.firstOrNull { it.itemId == item.itemId && it.present }
            drafts[item.itemId] = ShelfDraft(
                location = presentStatus?.location.orEmpty(),
                expiryDate = ExpiryDate.toDisplay(presentStatus?.expiryDate.orEmpty())
            )
        }
    }

    val shelfItems = data.items.filter { it.name.contains(shelfSearch, true) }
        .sortedBy { it.name.lowercase() }
    val presentStatuses = data.statuses.filter { it.present && (presentLocation == "All locations" || it.location == presentLocation) }
    val presentItems = presentStatuses.mapNotNull { status -> data.items.find { it.itemId == status.itemId }?.let { it to status } }
        .filter { it.first.name.contains(presentSearch, true) }
        .sortedBy { it.first.name.lowercase() }
    val masterItems = data.items.filter { it.name.contains(masterSearch, true) }.sortedBy { it.name.lowercase() }
    val presentIds = data.statuses.filter { it.present }.map { it.itemId }.toSet()
    val restockItems = data.items.filter { it.itemId !in presentIds }.sortedBy { it.name.lowercase() }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        if (vm.message.isNotBlank() && vm.message != "Preparing local grocery database…") {
            snackbarHostState.showSnackbar(vm.message)
        }
    }

    if (showRestoreConfirmation) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirmation = false },
            title = { Text("Restore from Google Sheets?") },
            text = {
                Text(
                    "This downloads the cloud copy and replaces the app's local inventory, " +
                        "including shelf statuses and hidden-item restore details. " +
                        "Any unsynced Android changes must be synced first. " +
                        "Nothing will be uploaded during this restore."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreConfirmation = false
                        vm.restoreFromCloud()
                    }
                ) { Text("Restore from Sheets") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirmation = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(snackbarHost = { SnackbarHost(hostState = snackbarHostState) }, topBar = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = "Grocery Shelf Manager logo",
                    modifier = Modifier.size(42.dp),
                    contentScale = ContentScale.Fit
                )
                Text("Grocery Shelf Manager", style = MaterialTheme.typography.headlineSmall)
            }
            TabRow(selectedTabIndex = selectedTab) {
                listOf("Update Shelves", "Present Items", "Master List", "Restock & Hide").forEachIndexed { index, label ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(label) })
                }
            }
        }
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                val today = java.time.LocalDate.now()
                val expiryRows = dashboard.statuses
                    .filter { it.present && it.expiryDate.isNotBlank() }
                    .mapNotNull { status ->
                        val item = data.items.firstOrNull { it.itemId == status.itemId } ?: return@mapNotNull null
                        val date = runCatching { java.time.LocalDate.parse(status.expiryDate) }.getOrNull()
                            ?: return@mapNotNull null
                        Triple(item.name, status.location, java.time.temporal.ChronoUnit.DAYS.between(today, date).toInt())
                    }
                val expiredRows = expiryRows.filter { it.third < 0 }.sortedBy { it.third }.take(3)
                val upcomingRows = expiryRows.filter { it.third in 0..30 }.sortedBy { it.third }.take(3)

                Card(
                    colors = CardDefaults.cardColors(containerColor = GroceryPalette.greenSoft)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Expiry Watch", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Top 3 expired and upcoming items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = vm::syncNow,
                                enabled = !vm.syncing && !vm.loading && !vm.saving
                            ) {
                                if (vm.syncing) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Sync Now")
                                }
                            }
                            OutlinedButton(
                                onClick = { showRestoreConfirmation = true },
                                enabled = !vm.syncing && !vm.loading && !vm.saving
                            ) {
                                Text("Restore")
                            }
                            TextButton(onClick = { expiryWatchExpanded = !expiryWatchExpanded }) {
                                Text(if (expiryWatchExpanded) "Hide" else "Show")
                            }
                        }
                        Text(
                            "Last sync: " + if (vm.lastSyncAt > 0L)
                                SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(Date(vm.lastSyncAt))
                            else "Never",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (expiryWatchExpanded) {
                            HorizontalDivider()
                            Text("Already expired · ${expiryRows.count { it.third < 0 }}", style = MaterialTheme.typography.labelLarge, color = Color(0xFF9B403A))
                            if (expiredRows.isEmpty()) {
                                Text("No expired items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                expiredRows.forEach { (name, location, days) ->
                                    Text("$name · $location · ${-days} day(s) overdue", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            HorizontalDivider()
                            Text("To be expired · ${expiryRows.count { it.third in 0..30 }}", style = MaterialTheme.typography.labelLarge, color = Color(0xFF93621D))
                            if (upcomingRows.isEmpty()) {
                                Text("No items expiring in the next 30 days", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                upcomingRows.forEach { (name, location, days) ->
                                    Text("$name · $location · ${if (days == 0) "expires today" else "$days day(s) left"}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.mint)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Update Shelves", style = MaterialTheme.typography.titleLarge)
                                Text("Search for an item, then select its storage rack and expiry date.", style = MaterialTheme.typography.bodyMedium)
                                OutlinedTextField(
                                    value = shelfSearch,
                                    onValueChange = { shelfSearch = it },
                                    modifier = Modifier.fillMaxWidth().onFocusChanged { focusState ->
                                        if (focusState.isFocused) expiryWatchExpanded = false
                                    },
                                    label = { Text("Search items") },
                                    placeholder = { Text("Type an item name") },
                                    singleLine = true
                                )
                                Text("${shelfItems.size} matching item(s)", style = MaterialTheme.typography.labelLarge)
                                Button(
                                    onClick = {
                                        val changes = mutableListOf<ShelfReviewChange>()
                                        data.items.forEach { item ->
                                            val draft = drafts[item.itemId] ?: ShelfDraft("", "")
                                            val currentPresent = data.statuses.filter {
                                                it.itemId == item.itemId && it.present
                                            }

                                            currentPresent.filter { it.location != draft.location }.forEach { old ->
                                                changes.add(
                                                    ShelfReviewChange(
                                                        itemId = item.itemId,
                                                        location = old.location,
                                                        present = false,
                                                        expiryDate = ExpiryDate.toDisplay(old.expiryDate)
                                                    )
                                                )
                                            }

                                            if (draft.location.isNotBlank()) {
                                                val selectedStatus = data.statuses.firstOrNull {
                                                    it.itemId == item.itemId && it.location == draft.location
                                                }
                                                val newExpiry = ExpiryDate.toStorage(draft.expiryDate)
                                                val oldExpiry = selectedStatus?.expiryDate.orEmpty()
                                                if (selectedStatus == null || !selectedStatus.present || oldExpiry != newExpiry) {
                                                    changes.add(
                                                        ShelfReviewChange(
                                                            itemId = item.itemId,
                                                            location = draft.location,
                                                            present = true,
                                                            expiryDate = draft.expiryDate
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                        vm.saveReview(changes)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !vm.saving && data.items.isNotEmpty()
                                ) {
                                    if (vm.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Text("Save Shelf Updates")
                                }
                            }
                        }
                    }
                    if (data.items.isEmpty()) {
                        item { EmptyDataCard(vm) }
                    } else if (shelfItems.isEmpty()) {
                        item { Text("No items match your search.", modifier = Modifier.padding(12.dp)) }
                    } else {
                        items(shelfItems, key = { it.itemId }) { item ->
                            val draft = drafts[item.itemId] ?: ShelfDraft("", "")
                            ShelfItemCard(
                                item = item,
                                draft = draft,
                                locations = data.locations,
                                onLocationChange = { selected ->
                                    drafts[item.itemId] = draft.copy(location = selected)
                                },
                                onExpiryChange = { date ->
                                    drafts[item.itemId] = draft.copy(expiryDate = date)
                                }
                            )
                        }
                    }
                }
                1 -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.blueSoft)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Present Items", style = MaterialTheme.typography.titleLarge)
                                Box {
                                    OutlinedButton(onClick = { presentLocationMenuExpanded = true }) { Text(presentLocation); Text("  ▾") }
                                    DropdownMenu(expanded = presentLocationMenuExpanded, onDismissRequest = { presentLocationMenuExpanded = false }) {
                                        (listOf("All locations") + data.locations.map { it.name }).forEach { loc ->
                                            DropdownMenuItem(text = { Text(loc) }, onClick = { presentLocation = loc; presentLocationMenuExpanded = false })
                                        }
                                    }
                                }
                                OutlinedTextField(presentSearch, { presentSearch = it }, Modifier.fillMaxWidth(), label = { Text("Search items") }, singleLine = true)
                                Text("${presentItems.size} present item(s)", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    if (presentItems.isEmpty()) item { Text("No present items match this filter.", modifier = Modifier.padding(12.dp)) }
                    items(presentItems, key = { it.second.itemId + it.second.location }) { (item, status) ->
                        val expiryDays = status.expiryDate.takeIf { it.isNotBlank() }?.let { raw ->
                            runCatching {
                                java.time.temporal.ChronoUnit.DAYS.between(
                                    java.time.LocalDate.now(),
                                    java.time.LocalDate.parse(raw)
                                ).toInt()
                            }.getOrNull()
                        }
                        val expired = expiryDays != null && expiryDays < 0
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (expired) GroceryPalette.roseTile else GroceryPalette.blueTile
                            )
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium)
                                Text(status.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (status.expiryDate.isNotBlank()) {
                                    Text(
                                        "Expiry: ${ExpiryDate.toDisplay(status.expiryDate)}" +
                                            (expiryDays?.let { " · ${if (it < 0) "${-it} days expired" else "$it days remaining" }" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (expired) Color(0xFF9B403A) else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
                2 -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.lavenderSoft)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Add to Master List", style = MaterialTheme.typography.titleLarge)
                                        Text("Add several groceries, then save them together.", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    FilledTonalButton(onClick = { newItemRows.add(NewMasterItem(location = data.locations.firstOrNull()?.name.orEmpty())) }) {
                                        Text("+ Add row")
                                    }
                                }
                                newItemRows.forEachIndexed { index, row ->
                                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = row.name,
                                                onValueChange = { newItemRows[index] = row.copy(name = it) },
                                                modifier = Modifier.fillMaxWidth(),
                                                label = { Text("Grocery item name") },
                                                placeholder = { Text("e.g. Toor dal") },
                                                singleLine = true
                                            )
                                            Box {
                                                OutlinedButton(onClick = { expandedMasterRow = index }, modifier = Modifier.fillMaxWidth(), enabled = data.locations.isNotEmpty()) {
                                                    Text("Storage shelf: ${row.location.ifBlank { "Select shelf" }}  ▾")
                                                }
                                                DropdownMenu(expanded = expandedMasterRow == index, onDismissRequest = { expandedMasterRow = -1 }) {
                                                    data.locations.forEach { loc ->
                                                        DropdownMenuItem(text = { Text(loc.name) }, onClick = {
                                                            newItemRows[index] = row.copy(location = loc.name)
                                                            expandedMasterRow = -1
                                                        })
                                                    }
                                                }
                                            }
                                            OutlinedTextField(
                                                value = row.expiryDate,
                                                onValueChange = { newItemRows[index] = row.copy(expiryDate = it) },
                                                modifier = Modifier.fillMaxWidth(),
                                                label = { Text("Expiry date (optional, dd-MM-yyyy)") },
                                                placeholder = { Text("31-12-2026") },
                                                singleLine = true
                                            )
                                            if (newItemRows.size > 1) {
                                                TextButton(onClick = { newItemRows.removeAt(index); expandedMasterRow = -1 }, modifier = Modifier.align(Alignment.End)) {
                                                    Text("Remove row", color = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${newItemRows.size} item row(s)", style = MaterialTheme.typography.bodySmall)
                                    Button(
                                        onClick = {
                                            val rows = newItemRows.map { it.copy(name = it.name.trim(), expiryDate = it.expiryDate.trim()) }
                                                .filter { it.name.isNotBlank() }
                                            vm.addItems(rows) { added ->
                                                if (added > 0) newItemRows.clear().also { newItemRows.add(NewMasterItem(location = data.locations.firstOrNull()?.name.orEmpty())) }
                                            }
                                        },
                                        enabled = !vm.saving && newItemRows.any { it.name.isNotBlank() && it.location.isNotBlank() } && data.locations.isNotEmpty()
                                    ) {
                                        if (vm.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Save all items")
                                    }
                                }
                                Text("Choose a shelf and optional expiry date for each item. New items are marked present on their selected shelf.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        OutlinedTextField(masterSearch, { masterSearch = it }, Modifier.fillMaxWidth(), label = { Text("Search master list") }, singleLine = true)
                        Text("${masterItems.size} item(s) in master list", style = MaterialTheme.typography.labelLarge)
                    }
                    items(masterItems, key = { it.itemId }) { item ->
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.lavenderTile)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                                    val places = data.statuses.filter { it.itemId == item.itemId && it.present }.joinToString { it.location }
                                    Text(if (places.isBlank()) "Not present" else places, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                3 -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.amberSoft)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Restock Suggestions", style = MaterialTheme.typography.titleLarge)
                                Text("Items that are not marked present in any storage location.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${restockItems.size} item(s) to restock", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    if (restockItems.isEmpty()) item { Text("No restock suggestions right now.", modifier = Modifier.padding(12.dp)) }
                    items(restockItems, key = { "restock-${it.itemId}" }) { item ->
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.amberTile)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(item.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { vm.hideItem(item.itemId) }, enabled = !vm.saving) { Text("Hide") }
                            }
                        }
                    }
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.roseSoft)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Hide List", style = MaterialTheme.typography.titleLarge)
                                Text("Hidden items are removed from active shelves and restock suggestions. Restore them whenever needed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${data.hiddenItems.size} hidden item(s)", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    if (data.hiddenItems.isEmpty()) item { Text("Your Hide List is empty.", modifier = Modifier.padding(12.dp)) }
                    items(data.hiddenItems, key = { "hidden-${it.itemId}" }) { hidden ->
                        Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.roseTile)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(hidden.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { vm.restoreItem(hidden.itemId) }, enabled = !vm.saving) { Text("Restore") }
                            }
                        }
                    }
                }
            }

            item {
                Card {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Local changes", style = MaterialTheme.typography.titleMedium)
                        Text("${dashboard.pendingCount} pending entries · cloud sync is not enabled", style = MaterialTheme.typography.bodySmall)
                        Text(vm.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDataCard(vm: GroceryViewModel) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("No grocery items loaded yet", style = MaterialTheme.typography.titleMedium)
            Text("Connect to the internet and retry the initial download. The app will continue to work with locally stored data when offline.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = vm::refreshInitialData, enabled = !vm.loading) {
                if (vm.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Retry initial download")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfItemCard(
    item: ItemEntity,
    draft: ShelfDraft,
    locations: List<StorageLocationEntity>,
    onLocationChange: (String) -> Unit,
    onExpiryChange: (String) -> Unit
) {
    var rackMenuExpanded by remember(item.itemId) { mutableStateOf(false) }
    val context = LocalContext.current

    Card(colors = CardDefaults.cardColors(containerColor = GroceryPalette.neutralTile)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(item.name, style = MaterialTheme.typography.titleMedium)
            if (item.category.isNotBlank()) {
                Text(item.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Box {
                OutlinedButton(
                    onClick = { rackMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (draft.location.isBlank()) "Select rack / Not on a shelf"
                        else draft.location,
                        modifier = Modifier.weight(1f)
                    )
                    Text("▾")
                }
                DropdownMenu(
                    expanded = rackMenuExpanded,
                    onDismissRequest = { rackMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Not on a shelf") },
                        onClick = {
                            onLocationChange("")
                            rackMenuExpanded = false
                        }
                    )
                    locations.forEach { location ->
                        DropdownMenuItem(
                            text = { Text(location.name) },
                            onClick = {
                                onLocationChange(location.name)
                                rackMenuExpanded = false
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft.expiryDate,
                    onValueChange = onExpiryChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("Expiry date") },
                    placeholder = { Text("dd-MM-yyyy") },
                    singleLine = true
                )
                TextButton(
                    onClick = {
                        val initialDate = runCatching {
                            java.time.LocalDate.parse(ExpiryDate.toStorage(draft.expiryDate))
                        }.getOrElse { java.time.LocalDate.now() }
                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                onExpiryChange("%02d-%02d-%04d".format(day, month + 1, year))
                            },
                            initialDate.year,
                            initialDate.monthValue - 1,
                            initialDate.dayOfMonth
                        ).show()
                    }
                ) { Text("📅") }
            }
            Text(
                "You can type the date or choose it from the calendar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
