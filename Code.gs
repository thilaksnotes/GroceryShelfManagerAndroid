const APP = {
  SPREADSHEET_ID: '',
  SHEETS: { MASTER: 'MasterList', STATUS: 'ShelfStatus', HIDE: 'HideList', LOCATIONS: 'StorageLocations' },
  LOCATIONS: ['Rack 1', 'Rack 2', 'Rack 3', 'Rack 4', 'Rack 5', 'Rack 6', 'Fridge']
};

// GitHub Pages reads via JSONP: ?action=read&callback=callbackName
// Mutations use a simple form POST with a "payload" field.
function doGet(e) {
  const p = e && e.parameter ? e.parameter : {};
  if (p.action === 'read') {
    const result = getInitialData();
    const callback = String(p.callback || '');
    if (callback) {
      if (!/^[A-Za-z_$][0-9A-Za-z_$\.]*$/.test(callback)) {
        return ContentService.createTextOutput('Invalid callback').setMimeType(ContentService.MimeType.TEXT);
      }
      return ContentService.createTextOutput(callback + '(' + JSON.stringify(result) + ');')
        .setMimeType(ContentService.MimeType.JAVASCRIPT);
    }
    return ContentService.createTextOutput(JSON.stringify(result)).setMimeType(ContentService.MimeType.JSON);
  }
  return ContentService.createTextOutput('Grocery Shelf Manager API is running. Use the GitHub Pages website.')
    .setMimeType(ContentService.MimeType.TEXT);
}

function doPost(e) {
  try {
    const raw = e && e.parameter ? e.parameter.payload : '';
    if (!raw) throw new Error('Missing payload.');
    const request = JSON.parse(raw);
    let data;
    switch (String(request.action || '')) {
      case 'addItem': data = addItem(request.payload || {}); break;
      case 'addItems': data = addItems(request.payload || {}); break;
      case 'saveLocationReview': data = saveLocationReview(request.payload || {}); break;
      case 'saveWeeklyReview': data = saveWeeklyReview(request.payload || {}); break;
      case 'hideItem': data = hideItem(request.payload && request.payload.itemId); break;
      case 'restoreItem': data = restoreItem(request.payload && request.payload.itemId); break;
      case 'addStorageLocation': data = addStorageLocation(request.payload || {}); break;
      case 'androidSync': data = syncAndroidBatch_(request.payload || {}); break;
      default: throw new Error(request.action +'Unknown API action.');
    }
    const response = String(request.action || '') === 'androidSync' ? data : {ok:true, data};
    return ContentService.createTextOutput(JSON.stringify(response))
      .setMimeType(ContentService.MimeType.JSON);
  } catch (err) {
    return ContentService.createTextOutput(JSON.stringify({ok:false, error:err && err.message ? err.message : String(err)}))
      .setMimeType(ContentService.MimeType.JSON);
  }
}

// Run setup() only if you have not already created the spreadsheet.
// If setup was run before, this reuses the spreadsheet ID in Script Properties.
function setup() {
  const props = PropertiesService.getScriptProperties();
  let id = APP.SPREADSHEET_ID || props.getProperty('SPREADSHEET_ID');
  let ss;
  if (id) ss = SpreadsheetApp.openById(id);
  else {
    ss = SpreadsheetApp.create('Grocery Shelf Manager Database');
    id = ss.getId();
    props.setProperty('SPREADSHEET_ID', id);
  }
  ensureSheet_(ss, APP.SHEETS.MASTER, ['itemId','name','category','createdAt']);
  ensureSheet_(ss, APP.SHEETS.STATUS, ['itemId','location','present','expiryDate','updatedAt']);
  ensureSheet_(ss, APP.SHEETS.HIDE, ['itemId','name','category','hiddenAt','statusBackupJson']);
  ensureLocationsSheet_(ss);
  Logger.log('Database spreadsheet: ' + ss.getUrl());
  return {message:'Setup complete', spreadsheetUrl:ss.getUrl(), spreadsheetId:id};
}

function getInitialData() {
  const ss = getDb_();
  const master = readObjects_(ss.getSheetByName(APP.SHEETS.MASTER));
  const statuses = readObjects_(ss.getSheetByName(APP.SHEETS.STATUS));
  const hidden = readObjects_(ss.getSheetByName(APP.SHEETS.HIDE));
  const items = master.map(x => ({itemId:String(x.itemId), name:String(x.name), category:String(x.category || '')}))
    .sort((a,b) => a.name.localeCompare(b.name));
  const statusList = statuses.map(x => ({
    itemId:String(x.itemId), location:String(x.location),
    present:String(x.present).toLowerCase() === 'true', expiryDate:toDateInput_(x.expiryDate)
  }));
  const hiddenItems = hidden.map(x => ({
    itemId:String(x.itemId), name:String(x.name), category:String(x.category || ''), hiddenAt:toDateInput_(x.hiddenAt)
  })).sort((a,b) => a.name.localeCompare(b.name));
  return {locations:getLocations_(ss), items, statuses:statusList, hiddenItems, today:toDateInput_(new Date())};
}

function addItem(input) {
  const name = clean_(input && input.name), category = clean_(input && input.category);
  if (!name) throw new Error('Enter a grocery item name.');
  const ss = getDb_(), masterSheet = ss.getSheetByName(APP.SHEETS.MASTER);
  const master = readObjects_(masterSheet);
  if (master.some(x => String(x.name).trim().toLowerCase() === name.toLowerCase())) throw new Error('This item is already in the active Master List.');
  if (readObjects_(ss.getSheetByName(APP.SHEETS.HIDE)).some(x => String(x.name).trim().toLowerCase() === name.toLowerCase())) throw new Error('This item is in the Hide List. Restore it instead of adding a duplicate.');
  const id = Utilities.getUuid();
  masterSheet.appendRow([id,name,category,new Date()]);
  const statusSheet = ss.getSheetByName(APP.SHEETS.STATUS);
  getLocations_(ss).forEach(location => statusSheet.appendRow([id,location,false,'',new Date()]));
  return getInitialData();
}


// Batch-create multiple groceries in one request.
// Reads the existing lists once and writes MasterList and ShelfStatus in batches.
function addItems(input) {
  const entries = input && input.items;
  if (!Array.isArray(entries) || entries.length === 0) throw new Error('Provide at least one item.');
  if (entries.length > 100) throw new Error('Save at most 100 items per batch.');

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = getDb_();
    const locations = getLocations_(ss);
    const normalized = [];
    const batchNames = new Set();
    const skipped = [];
    entries.forEach(entry => {
      const name = clean_(entry && entry.name);
      if (!name) return;
      const key = name.toLowerCase();
      if (batchNames.has(key)) { skipped.push(name); return; }
      batchNames.add(key);
      const location = String(entry.location || '');
      if (!locations.includes(location)) throw new Error('Invalid storage location for "' + name + '".');
      const expiryDate = String(entry.expiryDate || '');
      if (expiryDate && !/^\d{4}-\d{2}-\d{2}$/.test(expiryDate)) throw new Error('Invalid expiry date for "' + name + '".');
      normalized.push({name, key, location, expiryDate});
    });
    if (!normalized.length) throw new Error('Enter at least one valid grocery item.');

    const masterSheet = ss.getSheetByName(APP.SHEETS.MASTER);
    const statusSheet = ss.getSheetByName(APP.SHEETS.STATUS);
    const hideSheet = ss.getSheetByName(APP.SHEETS.HIDE);
    const existingNames = new Set(readObjects_(masterSheet).map(x => String(x.name || '').trim().toLowerCase()));
    readObjects_(hideSheet).forEach(x => existingNames.add(String(x.name || '').trim().toLowerCase()));

    const newItems = [];
    normalized.forEach(entry => {
      if (existingNames.has(entry.key)) { skipped.push(entry.name); return; }
      existingNames.add(entry.key);
      newItems.push({...entry, itemId: Utilities.getUuid()});
    });
    if (!newItems.length) {
      return {data:getInitialData(), savedCount:0, skipped};
    }

    const now = new Date();
    const masterRows = newItems.map(item => [item.itemId, item.name, '', now]);
    const firstMasterRow = masterSheet.getLastRow() + 1;
    masterSheet.getRange(firstMasterRow, 1, masterRows.length, masterRows[0].length).setValues(masterRows);

    const statusRows = [];
    newItems.forEach(item => locations.forEach(location => {
      const selected = location === item.location;
      const expiry = selected && item.expiryDate ? new Date(item.expiryDate + 'T12:00:00') : '';
      statusRows.push([item.itemId, location, selected, expiry, now]);
    }));
    const firstStatusRow = statusSheet.getLastRow() + 1;
    statusSheet.getRange(firstStatusRow, 1, statusRows.length, statusRows[0].length).setValues(statusRows);

    return {data:getInitialData(), savedCount:newItems.length, skipped};
  } finally {
    lock.releaseLock();
  }
}

function saveLocationReview(input) {
  const location = String(input && input.location || ''), entries = input && input.entries;
  if (!getLocations_(getDb_()).includes(location)) throw new Error('Invalid storage location.');
  if (!Array.isArray(entries)) throw new Error('No review entries were received.');
  const sh = getDb_().getSheetByName(APP.SHEETS.STATUS), values = sh.getDataRange().getValues();
  const headers = values.shift(), ix = Object.fromEntries(headers.map((h,i) => [String(h),i]));
  const rowByKey = new Map();
  values.forEach((r,i) => rowByKey.set(String(r[ix.itemId]) + '|' + String(r[ix.location]), i+2));
  const now = new Date();
  entries.forEach(e => {
    const itemId = String(e.itemId || ''), row = rowByKey.get(itemId + '|' + location);
    if (!itemId || !row) return;
    const expiry = e.expiryDate ? new Date(String(e.expiryDate) + 'T12:00:00') : '';
    sh.getRange(row, ix.present+1, 1, 3).setValues([[e.present === true, expiry, now]]);
  });
  return getInitialData();
}


// Save all My Shelves selections in one request and one batched ShelfStatus write.
// Each entry is {itemId, location, present, expiryDate}. Storage locations are read dynamically.
function saveWeeklyReview(input) {
  const entries = input && input.entries;
  if (!Array.isArray(entries)) throw new Error('No weekly review entries were received.');
  if (entries.length > 1000) throw new Error('Too many review entries in one batch.');

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = getDb_();
    const locations = getLocations_(ss);
    const sh = ss.getSheetByName(APP.SHEETS.STATUS);
    const values = sh.getDataRange().getValues();
    if (values.length < 2) return getInitialData();
    const headers = values[0].map(String);
    const ix = Object.fromEntries(headers.map((h, i) => [h, i]));
    ['itemId', 'location', 'present', 'expiryDate', 'updatedAt'].forEach(h => {
      if (ix[h] === undefined) throw new Error('Missing ShelfStatus column: ' + h);
    });

    const submitted = new Map();
    entries.forEach(e => {
      const itemId = String(e && e.itemId || '');
      const location = String(e && e.location || '');
      if (!itemId) return;
      if (!locations.includes(location)) throw new Error('Invalid storage location: ' + location);
      const expiryDate = String(e.expiryDate || '');
      if (expiryDate && !/^\d{4}-\d{2}-\d{2}$/.test(expiryDate)) throw new Error('Invalid expiry date for item ' + itemId);
      submitted.set(itemId, {location, present: e.present === true, expiryDate});
    });

    const now = new Date();
    const changed = values.slice(1).map(row => row.slice());
    changed.forEach(row => {
      const itemId = String(row[ix.itemId] || '');
      const chosen = submitted.get(itemId);
      if (!chosen) return;
      const location = String(row[ix.location] || '');
      const isChosenLocation = location === chosen.location;
      row[ix.present] = isChosenLocation && chosen.present;
      // Keep existing expiry dates on other locations; apply the entered date to the selected location.
      if (isChosenLocation) row[ix.expiryDate] = chosen.expiryDate ? new Date(chosen.expiryDate + 'T12:00:00') : '';
      row[ix.updatedAt] = now;
    });
    if (changed.length) sh.getRange(2, 1, changed.length, headers.length).setValues(changed);
    return getInitialData();
  } finally {
    lock.releaseLock();
  }
}

function hideItem(itemId) {
  const id = String(itemId || ''), ss = getDb_(), masterSheet = ss.getSheetByName(APP.SHEETS.MASTER);
  const item = readObjects_(masterSheet).find(x => String(x.itemId) === id);
  if (!item) throw new Error('Item is no longer in the active Master List.');
  const statusSheet = ss.getSheetByName(APP.SHEETS.STATUS);
  const statuses = readObjects_(statusSheet).filter(x => String(x.itemId) === id);
  ss.getSheetByName(APP.SHEETS.HIDE).appendRow([id,item.name,item.category || '',new Date(),JSON.stringify(statuses)]);
  deleteRowsForItem_(statusSheet,id,1); deleteRowsForItem_(masterSheet,id,1);
  return getInitialData();
}

function restoreItem(itemId) {
  const id = String(itemId || ''), ss = getDb_(), hideSheet = ss.getSheetByName(APP.SHEETS.HIDE);
  const item = readObjects_(hideSheet).find(x => String(x.itemId) === id);
  if (!item) throw new Error('Item not found in Hide List.');
  const masterSheet = ss.getSheetByName(APP.SHEETS.MASTER);
  if (readObjects_(masterSheet).some(x => String(x.name).trim().toLowerCase() === String(item.name).trim().toLowerCase())) throw new Error('An active item with this name already exists.');
  masterSheet.appendRow([id,item.name,item.category || '',new Date()]);
  let backup=[]; try { backup=JSON.parse(String(item.statusBackupJson || '[]')); } catch (_) {}
  const statusSheet=ss.getSheetByName(APP.SHEETS.STATUS), saved=new Map(backup.map(s=>[String(s.location),s]));
  getLocations_(ss).forEach(location=>{
    const s=saved.get(location);
    statusSheet.appendRow([id,location,s ? String(s.present).toLowerCase()==='true' : false,s && s.expiryDate ? s.expiryDate : '',new Date()]);
  });
  deleteRowsForItem_(hideSheet,id,1);
  return getInitialData();
}

function addStorageLocation(input) {
  const name = clean_(input && input.name);
  if (!name) throw new Error('Enter a storage location name.');
  const ss = getDb_();
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const locations = getLocations_(ss);
    if (locations.some(x => x.toLowerCase() === name.toLowerCase())) throw new Error('That storage location already exists.');
    const sh = ss.getSheetByName(APP.SHEETS.LOCATIONS);
    sh.appendRow([name, new Date()]);
    // Create an absent status record for every currently active item so weekly reviews can use this location.
    const items = readObjects_(ss.getSheetByName(APP.SHEETS.MASTER));
    if (items.length) {
      const now = new Date();
      const rows = items.map(item => [String(item.itemId), name, false, '', now]);
      const status = ss.getSheetByName(APP.SHEETS.STATUS);
      status.getRange(status.getLastRow()+1, 1, rows.length, rows[0].length).setValues(rows);
    }
    return getInitialData();
  } finally { lock.releaseLock(); }
}

function ensureLocationsSheet_(ss) {
  const sh = ensureSheet_(ss, APP.SHEETS.LOCATIONS, ['name','createdAt']);
  if (sh.getLastRow() < 2) sh.getRange(2,1,APP.LOCATIONS.length,2).setValues(APP.LOCATIONS.map((name,i)=>[name,new Date(2000,0,i+1)]));
  return sh;
}
function getLocations_(ss) {
  const sh = ss.getSheetByName(APP.SHEETS.LOCATIONS) || ensureLocationsSheet_(ss);
  const names = readObjects_(sh).map(r=>clean_(r.name)).filter(Boolean);
  return names.length ? [...new Set(names)] : APP.LOCATIONS.slice();
}

function getDb_() {
  const id = APP.SPREADSHEET_ID || PropertiesService.getScriptProperties().getProperty('SPREADSHEET_ID');
  if (!id) throw new Error('Database not set up. Run setup() in the Apps Script editor.');
  const ss=SpreadsheetApp.openById(id);
  [APP.SHEETS.MASTER,APP.SHEETS.STATUS,APP.SHEETS.HIDE].forEach(name=>{if(!ss.getSheetByName(name))throw new Error('Missing sheet '+name+'.');});
  ensureLocationsSheet_(ss);
  return ss;
}
function ensureSheet_(ss,name,headers) {
  let sh=ss.getSheetByName(name); if(!sh)sh=ss.insertSheet(name);
  if(sh.getLastRow()===0)sh.appendRow(headers);
  else {
    const existing=sh.getRange(1,1,1,Math.max(sh.getLastColumn(),headers.length)).getValues()[0];
    if(headers.some((h,i)=>String(existing[i]||'')!==h))throw new Error('Unexpected headers in '+name+'.');
  }
  return sh;
}
function readObjects_(sheet) {
  if(!sheet||sheet.getLastRow()<2)return [];
  const data=sheet.getDataRange().getValues(), headers=data.shift().map(String);
  return data.filter(row=>row.some(v=>v!=='')).map(row=>{const obj={};headers.forEach((h,i)=>obj[h]=row[i]);return obj;});
}
function deleteRowsForItem_(sheet,itemId,column) {
  const last=sheet.getLastRow(); if(last<2)return;
  const values=sheet.getRange(2,column,last-1,1).getValues();
  for(let i=values.length-1;i>=0;i--)if(String(values[i][0])===itemId)sheet.deleteRow(i+2);
}
function clean_(value){return String(value||'').replace(/\s+/g,' ').trim().slice(0,120);}
function toDateInput_(value){
  if(!value)return '';
  const d=value instanceof Date?value:new Date(value);
  if(isNaN(d.getTime()))return '';
  return Utilities.formatDate(d,Session.getScriptTimeZone(),'yyyy-MM-dd');
}
// ================================================================
// OPTIMIZED ANDROID SYNC HANDLER
// Replace the existing syncAndroidBatch_ and android* helper functions
// with this block. No new sheets or Script Properties are required.
// ================================================================

function syncAndroidBatch_(input) {
  const operations = input && input.operations;
  if (!Array.isArray(operations) || !operations.length) {
    throw new Error('No Android sync operations were supplied.');
  }
  if (operations.length > 100) throw new Error('Sync at most 100 operations per request.');

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = getDb_();
    const masterSheet = ss.getSheetByName(APP.SHEETS.MASTER);
    const statusSheet = ss.getSheetByName(APP.SHEETS.STATUS);
    const hideSheet = ss.getSheetByName(APP.SHEETS.HIDE);

    // Read each data sheet exactly once for this batch.
    const masterData = androidReadSheet_(masterSheet);
    const statusData = androidReadSheet_(statusSheet);
    const hideData = androidReadSheet_(hideSheet);

    const locations = getLocations_(ss);
    const mi = androidHeaderMap_(masterData.headers, ['itemId', 'name', 'category', 'createdAt'], APP.SHEETS.MASTER);
    const si = androidHeaderMap_(statusData.headers, ['itemId', 'location', 'present', 'expiryDate', 'updatedAt'], APP.SHEETS.STATUS);
    const hi = androidHeaderMap_(hideData.headers, ['itemId', 'name', 'category', 'hiddenAt', 'statusBackupJson'], APP.SHEETS.HIDE);

    let masterChanged = false;
    let statusChanged = false;
    let hideChanged = false;
    const results = [];

    operations.forEach(function(op) {
      const operationId = String(op && op.operationId || '');
      // Keep per-operation rollback in memory so a failed operation cannot
      // leave half-applied changes that would be written with other successes.
      const oldMaster = masterData.rows.map(function(row) { return row.slice(); });
      const oldStatus = statusData.rows.map(function(row) { return row.slice(); });
      const oldHide = hideData.rows.map(function(row) { return row.slice(); });
      const wasMasterChanged = masterChanged;
      const wasStatusChanged = statusChanged;
      const wasHideChanged = hideChanged;

      try {
        if (!operationId) throw new Error('Missing operation ID.');
        const payload = JSON.parse(String(op.payloadJson || '{}'));
        const type = String(op.operationType || '');

        if (type === 'ADD_ITEM') {
          androidBatchAddItem_(payload, masterData.rows, statusData.rows, hideData.rows, locations, mi, si, hi);
          masterChanged = true;
          statusChanged = true;
        } else if (type === 'SAVE_SHELF_REVIEW') {
          const changed = androidBatchSaveReview_(payload, statusData.rows, locations, si, statusData.headers.length);
          if (changed) statusChanged = true;
        } else if (type === 'HIDE_ITEM') {
          const changed = androidBatchHideItem_(payload, masterData.rows, statusData.rows, hideData.rows, mi, si, hi);
          if (changed) {
            masterChanged = true;
            statusChanged = true;
            hideChanged = true;
          }
        } else if (type === 'RESTORE_ITEM') {
          const changed = androidBatchRestoreItem_(payload, masterData.rows, statusData.rows, hideData.rows, locations, mi, si, hi);
          if (changed) {
            masterChanged = true;
            statusChanged = true;
            hideChanged = true;
          }
        } else {
          throw new Error('Unsupported Android operation: ' + type);
        }

        results.push({operationId: operationId, success: true, error: ''});
      } catch (err) {
        // Roll back only this operation in memory; continue reporting the
        // remaining operations individually.
        masterData.rows = oldMaster;
        statusData.rows = oldStatus;
        hideData.rows = oldHide;
        masterChanged = wasMasterChanged;
        statusChanged = wasStatusChanged;
        hideChanged = wasHideChanged;
        results.push({
          operationId: operationId,
          success: false,
          error: err && err.message ? err.message : String(err)
        });
      }
    });

    // One bulk write per changed sheet, after every operation has been applied.
    if (masterChanged) androidWriteSheet_(masterSheet, masterData.headers, masterData.rows);
    if (statusChanged) androidWriteSheet_(statusSheet, statusData.headers, statusData.rows);
    if (hideChanged) androidWriteSheet_(hideSheet, hideData.headers, hideData.rows);

    return {ok: true, results: results};
  } finally {
    lock.releaseLock();
  }
}

function androidReadSheet_(sheet) {
  const values = sheet.getDataRange().getValues();
  if (!values.length) throw new Error('Missing header row in ' + sheet.getName() + '.');
  return {headers: values[0].map(String), rows: values.slice(1).filter(function(row) {
    return row.some(function(value) { return value !== ''; });
  })};
}

function androidHeaderMap_(headers, required, sheetName) {
  const map = {};
  headers.forEach(function(name, index) { map[name] = index; });
  required.forEach(function(name) {
    if (map[name] === undefined) throw new Error('Missing ' + name + ' column in ' + sheetName + '.');
  });
  return map;
}

function androidWriteSheet_(sheet, headers, rows) {
  const oldDataRows = Math.max(0, sheet.getLastRow() - 1);
  if (oldDataRows > 0) sheet.getRange(2, 1, oldDataRows, headers.length).clearContent();
  if (rows.length > 0) {
    sheet.getRange(2, 1, rows.length, headers.length).setValues(rows);
  }
}

function androidBatchAddItem_(p, masterRows, statusRows, hideRows, locations, mi, si, hi) {
  const id = String(p.itemId || '');
  const name = clean_(p.name);
  const category = clean_(p.category);
  const location = String(p.location || '');
  const expiry = androidNormalizeExpiryDate_(p.expiryDate);
  if (!id || !name) throw new Error('Android item ID and name are required.');
  if (!locations.includes(location)) throw new Error('Invalid storage location: ' + location);
 

  const existing = masterRows.find(function(row) { return String(row[mi.itemId]) === id; });
  if (!existing) {
    if (masterRows.some(function(row) { return String(row[mi.name]).trim().toLowerCase() === name.toLowerCase(); })) {
      throw new Error('An active item with this name already exists.');
    }
    if (hideRows.some(function(row) { return String(row[hi.name]).trim().toLowerCase() === name.toLowerCase(); })) {
      throw new Error('This item is already in the Hide List.');
    }
    masterRows.push([id, name, category, new Date()]);
  }

  // Desired-state replacement makes retries safe after a lost response.
  for (let i = statusRows.length - 1; i >= 0; i--) {
    if (String(statusRows[i][si.itemId]) === id) statusRows.splice(i, 1);
  }
  const now = new Date();
  locations.forEach(function(loc) {
    const selected = loc === location;
    statusRows.push([
      id, loc, selected, selected && expiry ? new Date(expiry + 'T12:00:00') : '', now
    ]);
  });
}

function androidBatchSaveReview_(p, statusRows, locations, si, columnCount) {
  const id = String(p.itemId || '').trim();
  const location = String(p.location || '').trim();
  const expiry = androidNormalizeExpiryDate_(p.expiryDate);

  if (!id) throw new Error('Missing item ID.');
  if (!locations.includes(location)) {
    throw new Error('Invalid storage location: ' + location);
  }

  // IMPORTANT: locate only this item's row for the selected location.
  // Do not change any other location rows for this item.
  const row = statusRows.find(function(candidate) {
    return String(candidate[si.itemId]) === id &&
           String(candidate[si.location]) === location;
  });

  const now = new Date();

  if (row) {
    row[si.present] = p.present === true;
    row[si.expiryDate] = expiry
      ? new Date(expiry + 'T12:00:00')
      : '';
    row[si.updatedAt] = now;
  } else {
    // Create only the missing selected-location row; leave all other rows intact.
    const newRow = new Array(columnCount).fill('');
    newRow[si.itemId] = id;
    newRow[si.location] = location;
    newRow[si.present] = p.present === true;
    newRow[si.expiryDate] = expiry
      ? new Date(expiry + 'T12:00:00')
      : '';
    newRow[si.updatedAt] = now;
    statusRows.push(newRow);
  }

  return true;
}

function androidBatchHideItem_(p, masterRows, statusRows, hideRows, mi, si, hi) {
  const id = String(p.itemId || '');
  if (!id) throw new Error('Missing item ID.');
  if (hideRows.some(function(row) { return String(row[hi.itemId]) === id; })) return false;

  const itemIndex = masterRows.findIndex(function(row) { return String(row[mi.itemId]) === id; });
  if (itemIndex < 0) throw new Error('Item not found in active Master List.');
  const item = masterRows[itemIndex];

  let backup = String(p.statusBackupJson || '');
  if (!backup) {
    const statusObjects = statusRows.filter(function(row) { return String(row[si.itemId]) === id; })
      .map(function(row) {
        return {
          itemId: row[si.itemId],
          location: row[si.location],
          present: row[si.present],
          expiryDate: row[si.expiryDate],
          updatedAt: row[si.updatedAt]
        };
      });
    backup = JSON.stringify(statusObjects);
  }

  hideRows.push([id, item[mi.name], item[mi.category] || '', new Date(), backup]);
  masterRows.splice(itemIndex, 1);
  for (let i = statusRows.length - 1; i >= 0; i--) {
    if (String(statusRows[i][si.itemId]) === id) statusRows.splice(i, 1);
  }
  return true;
}

function androidBatchRestoreItem_(p, masterRows, statusRows, hideRows, locations, mi, si, hi) {
  const id = String(p.itemId || '');
  const name = clean_(p.name);
  const category = clean_(p.category);
  if (!id || !name) throw new Error('Android item ID and name are required to restore.');

  if (masterRows.some(function(row) { return String(row[mi.itemId]) === id; })) {
    for (let i = hideRows.length - 1; i >= 0; i--) {
      if (String(hideRows[i][hi.itemId]) === id) hideRows.splice(i, 1);
    }
    return true;
  }
  if (masterRows.some(function(row) { return String(row[mi.name]).trim().toLowerCase() === name.toLowerCase(); })) {
    throw new Error('An active item with this name already exists.');
  }

  const hiddenIndex = hideRows.findIndex(function(row) { return String(row[hi.itemId]) === id; });
  const hidden = hiddenIndex >= 0 ? hideRows[hiddenIndex] : null;
  let backup = [];
  try {
    backup = JSON.parse(String(p.statusBackupJson || (hidden && hidden[hi.statusBackupJson]) || '[]'));
  } catch (_) {
    throw new Error('The saved shelf-status backup is invalid.');
  }
  if (!Array.isArray(backup)) throw new Error('The saved shelf-status backup is invalid.');

  masterRows.push([id, name, category, new Date()]);
  const savedByLocation = new Map();
  backup.forEach(function(entry) { savedByLocation.set(String(entry.location), entry); });

  for (let i = statusRows.length - 1; i >= 0; i--) {
    if (String(statusRows[i][si.itemId]) === id) statusRows.splice(i, 1);
  }
  const now = new Date();
  locations.forEach(function(loc) {
    const saved = savedByLocation.get(loc);
    let expiryValue = saved && saved.expiryDate ? saved.expiryDate : '';
    if (typeof expiryValue === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(expiryValue)) {
      expiryValue = new Date(expiryValue + 'T12:00:00');
    }
    statusRows.push([
      id, loc,
      saved ? String(saved.present).toLowerCase() === 'true' : false,
      expiryValue,
      now
    ]);
  });

  if (hiddenIndex >= 0) hideRows.splice(hiddenIndex, 1);
  return true;
}
function androidNormalizeExpiryDate_(value) {
  const raw = String(value == null ? '' : value).trim();
  if (!raw) return '';

  let year, month, day;
  let match = raw.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (match) {
    year = Number(match[1]); month = Number(match[2]); day = Number(match[3]);
  } else {
    match = raw.match(/^(\d{2})-(\d{2})-(\d{4})$/);
    if (!match) throw new Error('Invalid expiry date. Expected dd-MM-yyyy or yyyy-MM-dd.');
    day = Number(match[1]); month = Number(match[2]); year = Number(match[3]);
  }

  const date = new Date(Date.UTC(year, month - 1, day));
  if (date.getUTCFullYear() !== year ||
      date.getUTCMonth() !== month - 1 ||
      date.getUTCDate() !== day) {
    throw new Error('Invalid expiry date: ' + raw);
  }

  return String(year).padStart(4, '0') + '-' +
         String(month).padStart(2, '0') + '-' +
         String(day).padStart(2, '0');
}
