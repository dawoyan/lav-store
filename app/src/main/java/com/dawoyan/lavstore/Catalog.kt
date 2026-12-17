package com.dawoyan.lavstore

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class StoreApp(val id: String, val name: String, val packageName: String, val shortDescription: String, val description: String, val developer: String, val category: String, val repositoryUrl: String, val featured: Boolean)
data class CatalogState(val url: String = "", val apps: List<StoreApp> = emptyList(), val loading: Boolean = false, val message: String? = null)

/** Public catalogs only. Private access requires an authenticated integration. */
class CatalogViewModel(app: Application) : AndroidViewModel(app) {
    private val preferences = app.getSharedPreferences("catalog", 0)
    private val _state = MutableStateFlow(CatalogState(url = preferences.getString("url", "") ?: ""))
    val state = _state.asStateFlow()
    init {
        val cached = preferences.getString("body", null)
        if (cached != null) runCatching { parse(cached) }.onSuccess { _state.value = _state.value.copy(apps = it, message = "Showing cached catalog") }
        if (_state.value.url.isNotBlank()) refresh()
    }
    fun setUrl(value: String) {
        val url = value.trim()
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        if (uri?.scheme != "https" || uri.host != "raw.githubusercontent.com" || uri.userInfo != null || uri.port != -1) {
            _state.value = _state.value.copy(message = "Enter an HTTPS raw.githubusercontent.com catalog URL.")
            return
        }
        preferences.edit().putString("url", url).remove("etag").remove("body").apply()
        _state.value = CatalogState(url = url)
        refresh()
    }
    fun refresh() {
        val url = _state.value.url
        if (url.isBlank() || _state.value.loading) return
        _state.value = _state.value.copy(loading = true, message = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetch(url) } }
            result.onSuccess { (body, etag) ->
                if (url != _state.value.url) return@onSuccess
                if (body != null) {
                    runCatching { parse(body) }.onSuccess { apps ->
                        preferences.edit().putString("body", body).putString("etag", etag).apply()
                        _state.value = _state.value.copy(apps = apps, loading = false, message = null)
                    }.onFailure { _state.value = _state.value.copy(loading = false, message = "Invalid catalog: ${it.message}") }
                } else _state.value = _state.value.copy(loading = false, message = "Catalog is up to date")
            }.onFailure { if (url == _state.value.url) _state.value = _state.value.copy(loading = false, message = "Couldn't refresh. ${it.message ?: "Check your connection."}") }
        }
    }
    private fun fetch(url: String): Pair<String?, String?> {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15000; connection.readTimeout = 15000
            connection.instanceFollowRedirects = false
            preferences.getString("etag", null)?.let { connection.setRequestProperty("If-None-Match", it) }
            return when (val code = connection.responseCode) {
                304 -> null to null
                200 -> {
                    val body = connection.inputStream.bufferedReader().use { it.readBounded(2_000_000) }
                    require(body.length <= 2_000_000) { "Catalog is too large" }
                    body to connection.getHeaderField("ETag")
                }
                else -> error("GitHub returned HTTP $code")
            }
        } finally { connection.disconnect() }
    }
    private fun parse(body: String): List<StoreApp> {
        val root = JSONObject(body)
        require(root.getInt("schemaVersion") == 1) { "Unsupported schema version" }
        val array = root.getJSONArray("apps")
        val ids = mutableSetOf<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                if (!item.optBoolean("enabled", true)) continue
                val id = item.getString("id"); require(id.isNotBlank() && ids.add(id)) { "Duplicate or empty app ID" }
                add(StoreApp(id, item.getString("name"), item.getString("packageName"), item.optString("shortDescription"), item.optString("description"), item.optString("developer"), item.optString("category"), item.getString("repositoryUrl"), item.optBoolean("featured")))
            }
        }
    }
}

internal fun java.io.Reader.readBounded(limit: Int): String {
    val result = StringBuilder()
    val buffer = CharArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(result.length + count <= limit) { "Response is too large" }
        result.append(buffer, 0, count)
    }
    return result.toString()
}
