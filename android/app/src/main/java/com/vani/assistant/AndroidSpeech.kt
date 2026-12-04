package com.vani.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Foreground, single-command recognizer. Its callbacks and lifecycle stay on the main thread. */
class AndroidCommandRecognizer(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var timeout: Runnable? = null
    private var recognizer: SpeechRecognizer? = null
    private var generation = 0L

    fun listen(onTranscript: (String) -> Unit, onFailure: (Int) -> Unit): Boolean {
        stop()
        val request = generation
        val engine = try {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return false
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (_: RuntimeException) {
            return false
        }
        recognizer = engine
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                if (request != generation) return
                val transcript = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                stop()
                if (transcript.isNullOrBlank()) onFailure(SpeechRecognizer.ERROR_NO_MATCH)
                else onTranscript(transcript)
            }

            override fun onError(error: Int) {
                if (request != generation) return
                stop()
                onFailure(error)
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        try {
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            })
        } catch (_: RuntimeException) {
            stop()
            return false
        }
        timeout = Runnable {
            if (request == generation) {
                stop()
                onFailure(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            }
        }.also { main.postDelayed(it, 15_000) }
        return true
    }

    fun stop() {
        generation++
        timeout?.let(main::removeCallbacks)
        timeout = null
        val engine = recognizer
        recognizer = null
        engine?.destroy()
    }
}

class OfflineSpeechOutput(
    context: Context,
    private val communicationAudio: Boolean = false,
) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var utteranceSequence = 0L

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            main.post {
                val initialized = engine ?: return@post
                if (status != TextToSpeech.SUCCESS) return@post
                val voice = initialized.voices.orEmpty().filter {
                    !it.isNetworkConnectionRequired && it.locale.language == Locale.ENGLISH.language &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                }.maxByOrNull { it.locale == Locale.US }
                val attributes = AudioAttributes.Builder()
                    .setUsage(if (communicationAudio) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                ready = voice != null && initialized.setVoice(voice) == TextToSpeech.SUCCESS &&
                    initialized.setAudioAttributes(attributes) == TextToSpeech.SUCCESS
            }
        }
    }

    fun speak(text: String): Boolean =
        queue(text, TextToSpeech.QUEUE_FLUSH)

    fun enqueue(text: String): Boolean = queue(text, TextToSpeech.QUEUE_ADD)

    private fun queue(text: String, mode: Int): Boolean =
        ready && engine?.speak(text, mode, null, "vani-${++utteranceSequence}") == TextToSpeech.SUCCESS

    fun stop() {
        engine?.stop()
    }

    override fun close() {
        ready = false
        engine?.shutdown()
        engine = null
    }
}
