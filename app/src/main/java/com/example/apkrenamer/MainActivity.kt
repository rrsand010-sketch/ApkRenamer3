package com.example.apkrenamer

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ApkEntry(
    val uri: Uri,
    val fileName: String,
    val appName: String,
    val packageName: String,
    val version: String,
    val size: Long
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ApkRenamerScreen() }
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: "application.apk"
        }
        return "application.apk"
    }

    private fun querySize(uri: Uri): Long {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) return it.getLong(0)
        }
        return 0L
    }

    private fun inspect(uri: Uri): ApkEntry {
        val name = queryName(uri)
        val info = try {
            contentResolver.openInputStream(uri)?.use { input ->
                val temp = cacheDir.resolve("inspect_${System.nanoTime()}.apk")
                try {
                    temp.outputStream().use { output -> input.copyTo(output) }
                    packageManager.getPackageArchiveInfo(
                        temp.absolutePath,
                        PackageManager.GET_ACTIVITIES or PackageManager.GET_META_DATA
                    )?.also { packageInfo ->
                        packageInfo.applicationInfo?.let { appInfo ->
                            appInfo.sourceDir = temp.absolutePath
                            appInfo.publicSourceDir = temp.absolutePath
                        }
                    }
                } finally {
                    temp.delete()
                }
            }
        } catch (_: Exception) { null }
        val app = info?.applicationInfo
        val label = try {
            if (app != null) packageManager.getApplicationLabel(app).toString()
            else name.removeSuffix(".apk")
        } catch (_: Exception) { name.removeSuffix(".apk") }
        return ApkEntry(
            uri, name, label,
            info?.packageName ?: "Package information unavailable",
            info?.let { "${it.versionName ?: "unknown"} (${it.versionCode})" } ?: "Unknown",
            querySize(uri)
        )
    }

    @Composable
    private fun ApkRenamerScreen() {
        val scope = rememberCoroutineScope()
        val entries = remember { mutableStateListOf<ApkEntry>() }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("Choose one or more APK files to get started.") }
        var template by remember { mutableStateOf("{name}_{version}") }
        var query by remember { mutableStateOf("") }
        var dark by remember { mutableStateOf(false) }

        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            if (uris.isNotEmpty()) scope.launch {
                busy = true
                val inspected = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        try {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        } catch (_: Exception) {}
                        try { inspect(uri) } catch (_: Exception) { null }
                    }
                }
                inspected.forEach { item ->
                    if (entries.none { it.uri == item.uri }) entries.add(item)
                }
                message = "${inspected.size} file(s) added."
                busy = false
            }
        }

        val filtered = entries.filter {
            it.fileName.contains(query, true) || it.appName.contains(query, true) ||
                it.packageName.contains(query, true)
        }

        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
            Scaffold(
                topBar = { TopAppBarCompat(dark = dark, onTheme = { dark = !dark }, count = entries.size) },
                floatingActionButton = {
                    ExtendedFloatingActionButton(
                        onClick = {
                            picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                        },
                        icon = { Icon(Icons.Default.Add, null) },
                        text = { Text("Add APK files") }
                    )
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Rename smarter.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "Inspect APK metadata and rename files without changing their contents.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        label = { Text("Search files, apps or package names") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Naming template", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = template, onValueChange = { template = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        supportingText = { Text("Tokens: {name}, {version}, {package}, {original}") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AssistChip(onClick = { template = "{name}_{version}" }, label = { Text("App + version") })
                        AssistChip(onClick = { template = "{package}_{version}" }, label = { Text("Package + version") })
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Selected APKs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { entries.clear(); message = "List cleared." }) { Text("Clear") }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (filtered.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Android, null,
                                    modifier = Modifier.size(44.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(if (entries.isEmpty()) "No APK files selected" else "No matching files")
                                Text(message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else {
                        LazyColumn(
                            Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = 90.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filtered, key = { it.uri.toString() }) { item ->
                                ApkCard(item = item, onRemove = { entries.remove(item) }, onRename = {
                                    val raw = template
                                        .replace("{name}", item.appName)
                                        .replace("{version}", item.version.substringBefore(" "))
                                        .replace("{package}", item.packageName)
                                        .replace("{original}", item.fileName.removeSuffix(".apk"))
                                    val safe = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.')
                                    if (safe.isBlank()) {
                                        message = "The generated filename is empty."
                                    } else scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            try {
                                                DocumentsContract.renameDocument(contentResolver, item.uri, "$safe.apk") != null
                                            } catch (_: Exception) { false }
                                        }
                                        message = if (result) "Renamed ${item.fileName}." else
                                            "Rename failed. The selected document provider may not support renaming."
                                        if (result) {
                                            val idx = entries.indexOf(item)
                                            if (idx >= 0) entries[idx] = item.copy(fileName = "$safe.apk")
                                        }
                                    }
                                })
                            }
                        }
                    }
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun TopAppBarCompat(dark: Boolean, onTheme: () -> Unit, count: Int) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.FolderZip, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("APK Renamer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Version 3.0 • $count files", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onTheme) {
                    Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Toggle theme")
                }
            }
        }
    }

    @Composable
    private fun ApkCard(item: ApkEntry, onRemove: () -> Unit, onRename: () -> Unit) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Android, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.appName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(item.fileName, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    IconButton(onClick = onRemove) { Icon(Icons.Default.Close, "Remove") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Package: ${item.packageName}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Version: ${item.version}  •  ${if (item.size > 0) android.text.format.Formatter.formatShortFileSize(this@MainActivity, item.size) else "Size unknown"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onRename, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DriveFileRenameOutline, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Rename this APK")
                }
            }
        }
    }
}
