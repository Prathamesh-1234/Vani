package com.vani.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Foreground activities and the Quick Settings tile use this on the main thread. */
internal class AssistantPower(initiallyEnabled: Boolean, private val persist: (Boolean) -> Unit) {
    private var state by mutableStateOf(initiallyEnabled)
    val enabled: Boolean get() = state

    private val observers = mutableSetOf<(Boolean) -> Unit>()

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        state = value
        persist(value)
        observers.toList().forEach { it(value) }
    }

    fun observe(observer: (Boolean) -> Unit): AutoCloseable {
        observers.add(observer)
        return AutoCloseable { observers.remove(observer) }
    }
}
