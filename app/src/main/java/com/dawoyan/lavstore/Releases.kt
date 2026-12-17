package com.dawoyan.lavstore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseAsset(val name: String, val size: Long, val downloads: Long, val url: String, val digest: String?)
data class GithubRelease(val name: String, val tag: String, val date: String, val notes: String, val prerelease: Boolean, val assets: List<ReleaseAsset>)
data class ReleaseState(val loading: Boolean = false, val releases: List<GithubRelease> = emptyList(), val error: String? = null)

/** Release metadata is untrusted: asset selection and installation must validate it separately. */
class ReleasesViewModel : ViewModel() {
    private val _state = MutableStateFlow(ReleaseState())
    val state = _state.asStateFlow()
    private var currentRepository = ""

    fun load(repositoryUrl: String) {
        if (repositoryUrl == currentRepository && (_state.value.loading || _state.value.releases.isNotEmpty())) return
        currentRepository = repositoryUrl
        _state.value = ReleaseState(loading = true)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { getReleases(repositoryUrl) } }
            if (currentRepository == repositoryUrl) _state.value = result.fold(
                onSuccess = { ReleaseState(releases = it) },
                onFailure = { ReleaseState(error = it.message ?: "Unable to load releases") }
            )
        }
    }
    fun retry() { val repository = currentRepository; currentRepository = ""; load(repository) }

    private fun getReleases(repository: String): List<GithubRelease> {
        val match = Regex("^https://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/?$").matchEntire(repository)
            ?: error("Repository URL must be https://github.com/owner/repository")
        val (owner, name) = match.destructured
        val releases = mutableListOf<GithubRelease>()
        for (page in 1..10) {
            val connection = URL("https://api.github.com/repos/$owner/$name/releases?per_page=100&page=$page").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                connection.setRequestProperty("User-Agent", "Lav-Store")
                val code = connection.responseCode
                if (code == 403 || code == 429) error("GitHub rate limit reached or access denied. Try again later.")
                if (code != 200) error("GitHub returned HTTP $code")
                val text = connection.inputStream.bufferedReader().use { it.readBounded(5_000_000) }
                require(text.length <= 5_000_000) { "GitHub response is too large" }
                val array = JSONArray(text)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    if (item.optBoolean("draft")) continue
                    val assets = item.optJSONArray("assets") ?: JSONArray()
                    val parsedAssets = buildList {
                        for (j in 0 until assets.length()) {
                            val asset = assets.getJSONObject(j)
                            val assetName = asset.optString("name")
                            if (!assetName.endsWith(".apk", ignoreCase = true) || asset.optString("state") != "uploaded") continue
                            add(ReleaseAsset(assetName, asset.optLong("size"), asset.optLong("download_count"), asset.optString("browser_download_url"), asset.optString("digest").takeUnless { it.isBlank() || it == "null" }))
                        }
                    }
                    val tag = item.optString("tag_name")
                    releases.add(GithubRelease(item.optString("name").ifBlank { tag }, tag, item.optString("published_at"), item.optString("body").takeUnless { it == "null" } ?: "", item.optBoolean("prerelease"), parsedAssets))
                }
                if (array.length() < 100) break
                if (page == 10) error("Repository has more releases than the current limit")
            } finally { connection.disconnect() }
        }
        return releases
    }
}
