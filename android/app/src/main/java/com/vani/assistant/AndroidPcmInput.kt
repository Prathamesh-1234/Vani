package com.vani.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Owns one recording. Construct, start, read, and close on the same worker.
 * Pass the ID of an actual input endpoint, not the communication sink ID.
 */
class AndroidPcmInput(
    context: Context,
    private val requiredInputId: Int,
) : PcmInput {
    override val format = PcmFormat(sampleRateHz = 16_000, channels = 1)
    private val recorder: AudioRecord
    private var closed = false

    init {
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED) { "Microphone permission is required." }
        val channelMask = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(format.sampleRateHz, channelMask, encoding)
        check(minimum > 0) { "16 kHz mono PCM capture is unavailable." }
        val audio = context.getSystemService(AudioManager::class.java)
        val inputDevice = audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.id == requiredInputId }
            ?: error("Selected microphone is unavailable.")

        recorder = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(format.sampleRateHz)
                .setChannelMask(channelMask)
                .setEncoding(encoding)
                .build())
            .setBufferSizeInBytes(maxOf(minimum, 2_560))
            .build()
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED && recorder.setPreferredDevice(inputDevice)) {
                "Selected microphone could not be configured."
            }
        } catch (failure: RuntimeException) {
            recorder.release()
            throw failure
        }
    }

    override fun start() {
        check(!closed)
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone failed to start." }
    }

    override fun read(samples: ShortArray): Int {
        check(!closed)
        val count = recorder.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
        if (count > 0) {
            check(recorder.routedDevice?.id == requiredInputId) { "Microphone route changed." }
        }
        return count
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        } finally {
            recorder.release()
        }
    }
}
