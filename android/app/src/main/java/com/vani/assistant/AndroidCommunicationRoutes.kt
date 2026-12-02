package com.vani.assistant

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Operate from the main thread, and close when the owning voice session ends. */
class AndroidCommunicationRoutes(
    context: Context,
    onChanged: (Int?) -> Unit,
) : CommunicationRoutes, AutoCloseable {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var closed = false
    private var selected = false
    private val listener = AudioManager.OnCommunicationDeviceChangedListener { device ->
        if (!closed) onChanged(device?.id)
    }

    init {
        audio.addOnCommunicationDeviceChangedListener(context.mainExecutor, listener)
    }

    override fun available(): List<CommunicationRoute> =
        audio.availableCommunicationDevices.map { device ->
            CommunicationRoute(device.id, device.productName.toString(), device.isVoiceHeadset())
        }

    override fun select(id: Int): Boolean {
        check(!closed)
        val device = audio.availableCommunicationDevices.firstOrNull { it.id == id } ?: return false
        selected = audio.setCommunicationDevice(device)
        return selected
    }

    override fun clear() {
        if (!selected) return
        selected = false
        audio.clearCommunicationDevice()
    }

    override fun close() {
        if (closed) return
        closed = true
        audio.removeOnCommunicationDeviceChangedListener(listener)
        clear()
    }

    private fun AudioDeviceInfo.isVoiceHeadset(): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET
}
