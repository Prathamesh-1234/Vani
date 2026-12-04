package com.vani.assistant

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/** Own the communication route on the main thread and release it when the lab goes away. */
class AndroidCommunicationRoutes(
    context: Context,
    onChanged: (Int?) -> Unit,
    onDevicesChanged: () -> Unit,
    onCallMode: () -> Unit,
) : CommunicationRoutes, AutoCloseable {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var closed = false
    private var selected = false
    private var ownsMode = false
    private val listener = AudioManager.OnCommunicationDeviceChangedListener { device ->
        if (!closed) onChanged(device?.id)
    }
    private val modeListener = AudioManager.OnModeChangedListener { mode ->
        if (!closed && (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE)) onCallMode()
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (!closed) onDevicesChanged()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (!closed) {
                onDevicesChanged()
                onChanged(currentRouteId)
            }
        }
    }

    init {
        audio.addOnCommunicationDeviceChangedListener(context.mainExecutor, listener)
        audio.addOnModeChangedListener(context.mainExecutor, modeListener)
        audio.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
    }

    val currentRouteId: Int? get() = audio.communicationDevice?.id
    val isInCall: Boolean get() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_RINGTONE

    override fun available(): List<CommunicationRoute> =
        audio.availableCommunicationDevices.map { device ->
            CommunicationRoute(device.id, device.productName.toString(), device.isVoiceHeadset())
        }

    override fun select(id: Int): Boolean {
        check(!closed)
        val device = audio.availableCommunicationDevices.firstOrNull { it.id == id } ?: return false
        if (audio.mode != AudioManager.MODE_NORMAL) return false
        try {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            ownsMode = true
            selected = audio.setCommunicationDevice(device)
            if (!selected) clear()
            return selected
        } catch (_: SecurityException) {
            clear()
            return false
        }
    }

    fun headsetInputId(activeRouteId: Int): Int? {
        val headset = audio.communicationDevice?.takeIf { it.id == activeRouteId && it.isVoiceHeadset() }
            ?: return null
        val inputs = audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.type == headset.type }
            .map { HeadsetInput(it.id, it.address) }
        return selectHeadsetInput(headset.address, inputs)
    }

    fun wiredInputs(): List<Pair<Int, String>> =
        audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.type in setOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY) }
            .map { it.id to it.productName.toString().ifBlank { "Wired microphone" } }

    fun phoneInputId(): Int? =
        audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.id

    override fun clear() {
        try {
            if (selected) audio.clearCommunicationDevice()
        } finally {
            selected = false
            if (ownsMode) {
                ownsMode = false
                audio.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        audio.unregisterAudioDeviceCallback(devices)
        audio.removeOnModeChangedListener(modeListener)
        audio.removeOnCommunicationDeviceChangedListener(listener)
        clear()
    }

    private fun AudioDeviceInfo.isVoiceHeadset(): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET
}
