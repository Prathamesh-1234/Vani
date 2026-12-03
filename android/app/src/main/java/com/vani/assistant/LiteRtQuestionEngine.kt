package com.vani.assistant

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.tool
import org.json.JSONArray
import org.json.JSONObject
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
    ): ModelReply = withContext(Dispatchers.Default) {
        lock.withLock {
            val ready = load(model)
            val config = ConversationConfig(
                systemInstruction = Contents.of(
                    "You are Vani, a helpful offline assistant. Answer the user's question directly in their language. " +
                        "Keep answers concise. If you are unsure, say so. Use an available Android tool only when the user asks for the action. " +
                        "Ask a clarifying question when a required tool parameter is missing. You cannot execute tools yourself. " +
                        "Never claim that you searched the web, checked a private account, or completed an external action.",
                ),
                initialMessages = recentAnswerContext(history).flatMap {
                    listOf(Message.user(it.question), Message.model(it.answer))
                },
                tools = if (model == LocalModel.QWEN) DeviceCapability.entries.map { tool(ProposalOnlyTool(it)) } else emptyList(),
                automaticToolCalling = false,
                maxOutputToken = 192,
            )
            ready.createConversation(config).use { session ->
                val answer = StringBuilder()
                val requests = linkedSetOf<ModelToolCall>()
                session.sendMessageAsync(prompt.take(1_000)).collect { message ->
                    message.toolCalls.take(2).forEach { requests.add(ModelToolCall(it.name, it.arguments)) }
                    if (requests.isEmpty()) {
                        val text = message.contents.toString()
                        answer.append(text)
                        if (text.isNotEmpty()) onText(answer.toString())
                    }
                }
                ModelReply(answer.toString().trim(), requests.toList())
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

private class ProposalOnlyTool(private val capability: DeviceCapability) : OpenApiTool {
    override fun getToolDescriptionJsonString(): String {
        val properties = JSONObject()
        val required = JSONArray()
        capability.parameters.forEach { (name, description) ->
            required.put(name)
            properties.put(name, JSONObject().put("type", "string").put("description", description))
        }
        return JSONObject()
            .put("name", capability.wireName)
            .put("description", capability.description)
            .put("parameters", JSONObject().put("type", "object").put("properties", properties)
                .put("required", required).put("additionalProperties", false))
            .toString()
    }

    override fun execute(paramsJsonString: String): String = error("Only the app may execute a confirmed tool.")
}