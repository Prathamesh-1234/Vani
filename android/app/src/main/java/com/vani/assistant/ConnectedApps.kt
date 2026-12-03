package com.vani.assistant

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateMapOf

internal class ConnectedApps(context: Context) {
    private val settings = context.getSharedPreferences("connected_apps", Context.MODE_PRIVATE)
    private val allowed = mutableStateMapOf<ConnectedApp, Boolean>().apply {
        for (app in ConnectedApp.entries) put(app, settings.getBoolean(app.name, app.defaultAllowed))
    }

    fun isAllowed(app: ConnectedApp): Boolean = allowed[app] == true

    fun setAllowed(app: ConnectedApp, value: Boolean) {
        allowed[app] = value
        settings.edit().putBoolean(app.name, value).apply()
    }
}

internal fun ComponentActivity.openApprovedSearch(action: AppHandoff): String? =
    openApprovedApp(action.app, handoffUrl(action), nativeSearchUrl(action))

internal fun ComponentActivity.openApprovedApp(app: ConnectedApp, url: String): String? =
    openApprovedApp(app, url, url)

internal fun ComponentActivity.openApprovedBrowserSearch(action: AppHandoff): String? =
    openApprovedApp(action.app, handoffUrl(action), nativeUrl = null)

private fun ComponentActivity.openApprovedApp(app: ConnectedApp, url: String, nativeUrl: String?): String? {
    val vani = application as VaniApplication
    if (!vani.power.enabled || getSystemService(KeyguardManager::class.java).isDeviceLocked) {
        return "Turn Vani on and unlock the phone to continue."
    }
    if (!vani.connectedApps.isAllowed(app)) return "Allow ${app.title} in Setup & tools first."

    val uri = Uri.parse(url)
    val hosts = when (app) {
        ConnectedApp.Browser -> setOf("www.google.com", "open-meteo.com", "huggingface.co")
        ConnectedApp.Maps -> setOf("www.google.com")
        ConnectedApp.YouTube -> setOf("www.youtube.com")
        ConnectedApp.PlayStore -> setOf("play.google.com")
    }
    if (uri.scheme != "https" || uri.host !in hosts || uri.userInfo != null || uri.port != -1) {
        return "This link is outside the approved apps."
    }
    val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    fun launch(target: Intent): Boolean = try {
        startActivity(target)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
    if (nativeUrl != null && app.packageName != null) {
        val native = Intent(Intent.ACTION_VIEW, Uri.parse(nativeUrl)).setPackage(app.packageName)
        if (launch(native)) return null
    }
    if (vani.connectedApps.isAllowed(ConnectedApp.Browser)) {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val browser = packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeUnless { it == "android" || it == "com.android.intentresolver" }
        if (browser != null && launch(Intent(intent).setPackage(browser))) return null
    }
    return "No approved app could open this action."
}
