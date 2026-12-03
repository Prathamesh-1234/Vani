package com.vani.assistant

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns one warm text-only engine. It has no authority to invoke tools or access user data. */
class LiteRtQuestionEngine(context: Context, private val models: LocalModelFiles) {
    private val cacheDir = context.cacheDir.absolutePath
    private val lock = Mutex()
    private var engine: Engine? = null
    private var loaded: LocalModel? = null

    suspend fun answer(
        model: LocalModel,
        prompt: String,
        history: List<AnswerTurn>,
        onText: suspend (String) -> Unit,
    ): String = withContext(Dispatchers.Default) {
        lock.withLock {
            val ready = load(model)
            val config = ConversationConfig(
                systemInstruction = Contents.of(
                    "You are Vani, a helpful offline assistant. Answer the user's question directly in their language. " +
                        "Keep answers concise. If you are unsure, say so. You cannot access live information or take actions. " +
                        "Never claim that you searched the web, checked a private account, or completed an external action.",
                ),
                initialMessages = recentAnswerContext(history).flatMap {
                    listOf(Message.user(it.question), Message.model(it.answer))
                },
                automaticToolCalling = false,
                maxOutputToken = 192,
            )
            ready.createConversation(config).use { session ->
                val answer = StringBuilder()
                session.sendMessageAsync(prompt.take(1_000)).collect { message ->
                    if (message.toolCalls.isEmpty()) {
                        val text = message.contents.toString()
                        answer.append(text)
                        if (text.isNotEmpty()) onText(answer.toString())
                    }
                }
                answer.toString().trim()
            }
        }
    }

    suspend fun release() = withContext(Dispatchers.Default) {
        lock.withLock {
            engine?.close()
            engine = null
            loaded = null
        }
    }

    private fun load(model: LocalModel): Engine {
        engine?.let { current ->
            if (loaded == model) return current
            current.close()
            engine = null
            loaded = null
        }
        Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
        val next = Engine(EngineConfig(
            modelPath = models.file(model).absolutePath,
            backend = Backend.CPU(),
            maxNumTokens = 3_072,
            cacheDir = cacheDir,
        ))
        try {
            next.initialize()
        } catch (failure: RuntimeException) {
            runCatching { next.close() }
            throw failure
        }
        engine = next
        loaded = model
        return next
    }
}
