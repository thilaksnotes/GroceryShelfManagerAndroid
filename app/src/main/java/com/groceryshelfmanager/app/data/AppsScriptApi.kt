package com.groceryshelfmanager.app.data

import com.google.gson.Gson
import com.groceryshelfmanager.app.data.remote.CloudSnapshot
import com.groceryshelfmanager.app.data.remote.AndroidSyncResponse
import com.groceryshelfmanager.app.data.remote.PendingOperation
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.FormBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppsScriptApi(private val endpoint: String) {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(40, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    private val gson = Gson()

    suspend fun fetchSnapshot(): CloudSnapshot = withContext(Dispatchers.IO) {
        val url = endpoint + if (endpoint.contains('?')) "&action=read" else "?action=read"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Google Sheets request failed: HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("The Apps Script API returned an empty response.")
            try { gson.fromJson(body, CloudSnapshot::class.java) }
            catch (ex: Exception) { throw IOException("Could not read the Grocery Shelf Manager data: ${ex.message}", ex) }
        }
    }
    suspend fun syncOperations(operations: List<PendingOperation>): AndroidSyncResponse = withContext(Dispatchers.IO) {
        val payload = gson.toJson(mapOf("action" to "androidSync", "payload" to mapOf("operations" to operations)))
        val body = FormBody.Builder().add("payload", payload).build()
        val request = Request.Builder().url(endpoint).post(body).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Google Sheets sync failed: HTTP ${response.code}")
            val responseBody = response.body?.string() ?: throw IOException("The Apps Script sync returned an empty response.")
            try { gson.fromJson(responseBody, AndroidSyncResponse::class.java) }
            catch (ex: Exception) { throw IOException("Could not read the sync response: ${ex.message}", ex) }
        }
    }

}
