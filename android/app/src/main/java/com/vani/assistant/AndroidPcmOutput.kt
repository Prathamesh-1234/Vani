package com.vani.assistant

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/** One streaming track for one utterance. The Android communication route is owned separately. */
class AndroidPcmOutput(sampleRateHz: Int) : PcmOutput {
    private val track: AudioTrack

    init {
        val channelMask = AudioFormat.CHANNEL_OUT_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioTrack.getMinBufferSize(sampleRateHz, channelMask, encoding)
        check(minimum > 0) { "Mono PCM playback is unavailable at $sampleRateHz Hz." }
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(sampleRateHz)
                .setChannelMask(channelMask)
                .setEncoding(encoding)
                .build())
            .setBufferSizeInBytes(minimum)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            error("PCM playback could not be initialized.")
        }
    }

    override val playedSamples: Long
        get() = track.playbackHeadPosition.toLong() and 0xffff_ffffL

    override fun start() = track.play()

    override fun write(samples: ShortArray, offset: Int): Int =
        track.write(samples, offset, samples.size - offset, AudioTrack.WRITE_NON_BLOCKING)

    override fun discard() {
        track.pause()
        track.flush()
    }

    override fun close() = track.release()
}
