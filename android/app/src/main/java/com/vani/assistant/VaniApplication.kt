package com.vani.assistant

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VaniApplication : Application() {
    internal val power by lazy {
        val settings = getSharedPreferences("assistant_power", MODE_PRIVATE)
        AssistantPower(settings.getBoolean("enabled", true)) { enabled ->
            settings.edit().putBoolean("enabled", enabled).apply()
        }
    }

    internal val connectedApps by lazy { ConnectedApps(this) }

    val modelFiles by lazy { LocalModelFiles(this) }
    private val modelEngine = lazy { LiteRtQuestionEngine(this, modelFiles) }
    val questions: LiteRtQuestionEngine by modelEngine

    override fun onLowMemory() {
        if (modelEngine.isInitialized()) {
            CoroutineScope(Dispatchers.Default).launch { runCatching { questions.release() } }
        }
        super.onLowMemory()
    }
}
