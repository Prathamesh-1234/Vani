package com.vani.assistant

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class InstalledApp(val packageName: String, val label: String, val installedAt: Long, val allowed: Boolean)

private class InstalledApps(context: Context) {
    private val packages = context.packageManager
    private val ownPackage = context.packageName
    private val settings = context.getSharedPreferences("allowed_installed_apps", Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    private fun installedAt(name: String): Long? = try {
        packages.getPackageInfo(name, 0).firstInstallTime
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    @Suppress("DEPRECATION")
    fun list(): List<InstalledApp> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.exported && it.activityInfo.packageName != ownPackage }
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { entry ->
                val name = entry.activityInfo.packageName
                val installedAt = installedAt(name) ?: return@mapNotNull null
                InstalledApp(name, entry.activityInfo.applicationInfo.loadLabel(packages).toString(),
                    installedAt, settings.getLong(name, -1L) == installedAt)
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    fun icon(name: String): ImageBitmap? = try {
        packages.getApplicationIcon(name).toBitmap(width = 96, height = 96).asImageBitmap()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun setAllowed(app: InstalledApp, enabled: Boolean) {
        val update = settings.edit()
        if (enabled) update.putLong(app.packageName, app.installedAt) else update.remove(app.packageName)
        update.apply()
    }

    fun launchIntent(app: InstalledApp): Intent? {
        val installedAt = installedAt(app.packageName) ?: return null
        if (settings.getLong(app.packageName, -1L) != installedAt) return null
        return packages.getLaunchIntentForPackage(app.packageName)?.takeIf {
            it.component?.packageName == app.packageName
        }
    }
}

class InstalledAppsActivity : ComponentActivity() {
    private val power get() = (application as VaniApplication).power
    private val inventory by lazy { InstalledApps(this) }
    private var apps by mutableStateOf<List<InstalledApp>>(emptyList())
    private var filter by mutableStateOf("")
    private var status by mutableStateOf("")
    private var loading by mutableStateOf(false)
    private var refresh: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        filter = savedInstanceState?.getString("filter") ?: intent.getStringExtra(EXTRA_NAME).orEmpty().take(90)
        enableEdgeToEdge()
        setContent {
            VaniTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                        VaniHeader("Apps", "Choose which apps Vani can open", power, onBack = ::finish)
                        if (!power.enabled) {
                            PausedVani(power, Modifier.padding(horizontal = 20.dp))
                            return@Column
                        }
                        OutlinedTextField(
                            filter, { filter = it.take(90) }, label = { Text("Find an installed app") },
                            leadingIcon = { VaniSymbol(R.drawable.ic_symbol_search) },
                            singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        )
                        VaniNotice(status, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
                        val matches = if (loading) emptyList() else apps.filter { it.label.contains(filter.trim(), ignoreCase = true) }
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
                        ) {
                            if (loading) item { Text("Finding apps…") }
                            if (!loading && matches.isEmpty()) item { Text("No installed app matches. Try another name.") }
                            itemsIndexed(matches, key = { _, app -> app.packageName }) { index, app ->
                                val icon by produceState<ImageBitmap?>(null, app.packageName, app.installedAt) {
                                    value = withContext(Dispatchers.IO) { inventory.icon(app.packageName) }
                                }
                                val duplicateLabel = matches.any {
                                    it.packageName != app.packageName && it.label.equals(app.label, ignoreCase = true)
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(30.dp)) }
                                        ?: VaniSymbol(R.drawable.ic_symbol_apps, 30.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(app.label, style = MaterialTheme.typography.titleMedium)
                                        if (duplicateLabel) Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Switch(
                                        checked = app.allowed,
                                        onCheckedChange = { value ->
                                            if (power.enabled) {
                                                inventory.setAllowed(app, value)
                                                apps = apps.map { if (it.packageName == app.packageName) it.copy(allowed = value) else it }
                                            }
                                        },
                                        modifier = Modifier.semantics { contentDescription = "Allow " + app.label },
                                    )
                                }
                                if (app.allowed) {
                                    TextButton(onClick = { open(app) }, modifier = Modifier.padding(start = 34.dp)) {
                                        VaniActionLabel(R.drawable.ic_symbol_open_in_new, "Open " + app.label)
                                    }
                                }
                                if (index < matches.lastIndex) HorizontalDivider(Modifier.padding(start = 42.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        refresh?.cancel()
        loading = true
        refresh = lifecycleScope.launch {
            apps = withContext(Dispatchers.IO) { inventory.list() }
            loading = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("filter", filter)
    }

    private fun open(app: InstalledApp) {
        if (!power.enabled || getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            status = "Turn Vani on and unlock the phone to continue."
            return
        }
        val launch = inventory.launchIntent(app)
        status = if (launch == null) {
            "The app is unavailable or needs approval again."
        } else try {
            startActivity(launch)
            ""
        } catch (_: ActivityNotFoundException) {
            "The app is no longer available."
        } catch (_: SecurityException) {
            "Android blocked this launch."
        }
    }

    companion object {
        const val EXTRA_NAME = "com.vani.assistant.APP_NAME"
    }
}
