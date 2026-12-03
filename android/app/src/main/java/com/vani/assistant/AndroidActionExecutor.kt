package com.vani.assistant

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class AndroidActionExecutor(private val activity: ComponentActivity) {
    val unlocked: Boolean get() = !activity.getSystemService(KeyguardManager::class.java).isDeviceLocked

    suspend fun execute(action: AndroidAction): String {
        if (!unlocked) return "Unlock the phone before using Android tools."
        if (action is AndroidAction.Note) {
            withContext(Dispatchers.IO) { MemoryRepository.create(activity).save(action.text) }
            return "Note saved on this phone."
        }
        if (action is AndroidAction.Directions) {
            return activity.openApprovedApp(ConnectedApp.Maps, mapsDirectionsUrl(action.destination))
                ?: "Opened Maps directions."
        }
        val intent = when (action) {
            AndroidAction.CalendarToday -> localTools("calendar")
            AndroidAction.PickContact -> localTools("contact")
            is AndroidAction.DraftEvent -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
                putExtra(CalendarContract.Events.TITLE, action.event.title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, action.event.startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, action.event.endMillis)
            }
            is AndroidAction.Dial -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", action.number, null))
            is AndroidAction.Sms -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", action.number, null))
                .putExtra("sms_body", action.text)
            is AndroidAction.Directions -> error("Directions use the approved app handoff.")
            is AndroidAction.Timer -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, action.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            is AndroidAction.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, action.hour).putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            is AndroidAction.Settings -> Intent(settingIntent(action.page)).apply {
                if (action.page == "notification") putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            }
            AndroidAction.Camera -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            is AndroidAction.Note -> error("Note is handled by the local store.")
        }
        return try {
            activity.startActivity(intent)
            "Opened the Android tool."
        } catch (_: ActivityNotFoundException) {
            "No installed app handles this action."
        } catch (_: SecurityException) {
            "Android blocked this action."
        }
    }

    private fun localTools(tool: String): Intent =
        Intent(activity, LocalToolsActivity::class.java).putExtra(LocalToolsActivity.EXTRA_REQUEST, tool)

    private fun settingIntent(page: String): String = when (page) {
        "wifi" -> Settings.ACTION_WIFI_SETTINGS
        "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
        "sound" -> Settings.ACTION_SOUND_SETTINGS
        "display" -> Settings.ACTION_DISPLAY_SETTINGS
        "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
        "notification" -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
        else -> error("Unsupported settings page.")
    }
}

internal fun AndroidAction.preview(): String = when (this) {
    AndroidAction.CalendarToday -> "Read today's events from Calendar."
    AndroidAction.PickContact -> "Open the system contact picker. You choose the number."
    is AndroidAction.DraftEvent -> {
        val local = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
        "Review “${event.title}” at ${local.format(Instant.ofEpochMilli(event.startMillis))} in Calendar."
    }
    is AndroidAction.Note -> "Save this note on the phone: $text"
    is AndroidAction.Dial -> "Open the dialer with $number."
    is AndroidAction.Sms -> "Review a message to $number: $text"
    is AndroidAction.Directions -> "Open Maps directions to $destination."
    is AndroidAction.Timer -> "Open Clock for a $seconds-second timer."
    is AndroidAction.Alarm -> "Open Clock for an alarm at %02d:%02d.".format(hour, minute)
    is AndroidAction.Settings -> "Open $page settings."
    AndroidAction.Camera -> "Open the camera."
}
