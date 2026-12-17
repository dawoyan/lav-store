package com.dawoyan.lavstore

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { LavApp() } }
}
private val palette = lightColorScheme(primary = Color(0xFF286B53), secondary = Color(0xFF52664C), surface = Color(0xFFF8FAF4))

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LavApp(model: CatalogViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var selected by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<StoreApp?>(null) }
    var editing by remember { mutableStateOf(false) }
    var input by remember(state.url) { mutableStateOf(state.url) }
    var search by remember { mutableStateOf("") }
    val names = listOf("Discover", "My Apps", "Updates", "Activity", "Profile")
    val icons = listOf(Icons.Default.Home, Icons.Default.Apps, Icons.Default.Update, Icons.AutoMirrored.Filled.List, Icons.Default.Person)
    MaterialTheme(colorScheme = palette) {
        Scaffold(topBar = { TopAppBar(title = { Text(if (detail == null) "Lav Store" else detail!!.name, fontWeight = FontWeight.SemiBold) }, navigationIcon = { if (detail != null) IconButton(onClick = { detail = null }) { Icon(Icons.Default.ArrowBack, "Back") } }, actions = { if (state.url.isNotBlank()) IconButton(onClick = model::refresh) { Icon(Icons.Default.Refresh, "Refresh catalog") } }) }, bottomBar = {
            if (detail == null) NavigationBar { names.forEachIndexed { i, name -> NavigationBarItem(selected = selected == i, onClick = { selected = i }, icon = { Icon(icons[i], null) }, label = { Text(name) }) } }
        }) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.message?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                if (detail != null) Detail(detail!!)
                else when (selected) {
                    0 -> {
                        if (state.url.isBlank()) Empty("Connect your catalog", "Add the raw GitHub URL for your apps.json file to start browsing.", "Configure catalog") { editing = true }
                        else {
                            OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Search apps") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                            val apps = state.apps.filter { search.isBlank() || listOf(it.name, it.shortDescription, it.category).any { s -> s.contains(search, true) } }
                            if (apps.isEmpty() && !state.loading) Empty("No apps found", "The catalog has no matching enabled apps.", "Refresh") { model.refresh() }
                            else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                item { Text("Discover", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Spacer(Modifier.height(4.dp)); Text("Apps from your catalog", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                items(apps, key = { it.id }) { app -> AppCard(app) { detail = app } }
                            }
                        }
                    }
                    4 -> Column(Modifier.padding(20.dp)) { Text("Catalog", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(8.dp)); Text(state.url.ifBlank { "Not configured" }); Spacer(Modifier.height(12.dp)); OutlinedButton(onClick = { editing = true }) { Text("Configure catalog") }; Spacer(Modifier.height(24.dp)); Text("About Lav Store", style = MaterialTheme.typography.titleLarge); Text("Catalog browsing is available. Downloading, installation and account features are still under development.") }
                    else -> Empty(names[selected], "This section is not available yet.", null, {})
                }
            }
        }
        if (editing) AlertDialog(onDismissRequest = { editing = false }, title = { Text("Catalog URL") }, text = { Column { Text("Use the HTTPS raw.githubusercontent.com URL for your public apps.json."); OutlinedTextField(input, { input = it }, label = { Text("Catalog URL") }, singleLine = true) } }, confirmButton = { TextButton(onClick = { model.setUrl(input); editing = false }) { Text("Save") } }, dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } })
    }
}
@Composable private fun Empty(title: String, description: String, action: String?, onClick: () -> Unit) { Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant); if (action != null) Button(onClick = onClick) { Text(action) } } }
@Composable private fun AppCard(app: StoreApp, onClick: () -> Unit) { Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(18.dp)) { Column(Modifier.padding(18.dp)) { Row { Text(app.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)); if (app.featured) Text("Featured", color = MaterialTheme.colorScheme.primary) }; if (app.developer.isNotBlank()) Text(app.developer, style = MaterialTheme.typography.labelMedium); Spacer(Modifier.height(8.dp)); Text(app.shortDescription); if (app.category.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(app.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) } } } }
@Composable private fun Detail(app: StoreApp, releasesModel: ReleasesViewModel = viewModel()) {
    val context = LocalContext.current
    val releaseState by releasesModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(app.repositoryUrl) { releasesModel.load(app.repositoryUrl) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(app.name, style = MaterialTheme.typography.headlineMedium)
        Text(app.developer)
        Text(app.description.ifBlank { app.shortDescription })
        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { val uri = Uri.parse(app.repositoryUrl); if (uri.scheme == "https" && uri.host == "github.com") context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }) { Text("View repository") }
        HorizontalDivider()
        Text("Releases", style = MaterialTheme.typography.titleLarge)
        if (releaseState.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        releaseState.error?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton(onClick = releasesModel::retry) { Text("Retry") } }
        if (!releaseState.loading && releaseState.error == null && releaseState.releases.isEmpty()) Text("No published releases found.")
        releaseState.releases.forEach { release ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(release.name, style = MaterialTheme.typography.titleMedium)
                Text("${release.tag} · ${if (release.prerelease) "Beta" else "Stable"} · ${release.date.take(10)}", style = MaterialTheme.typography.bodySmall)
                if (release.notes.isNotBlank()) Text(release.notes, maxLines = 8)
                if (release.assets.isEmpty()) Text("No APK assets", style = MaterialTheme.typography.bodySmall)
                release.assets.forEach { asset -> Text("${asset.name} · ${android.text.format.Formatter.formatFileSize(context, asset.size)} · ${asset.downloads} downloads", style = MaterialTheme.typography.bodyMedium) }
            } }
        }
        Text("Direct installation and APK verification are not available yet.", style = MaterialTheme.typography.bodySmall)
    }
}
