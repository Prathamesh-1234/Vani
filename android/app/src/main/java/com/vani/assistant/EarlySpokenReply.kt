package com.vani.assistant

import java.text.BreakIterator
import java.util.Locale

/** Starts the first complete sentence early and queues the remainder once generation finishes. */
internal class EarlySpokenReply(private val enqueue: (String) -> Boolean) {
    private val sentences = BreakIterator.getSentenceInstance(Locale.ENGLISH)
    private var queuedCharacters = 0

    fun update(draft: String) {
        if (queuedCharacters != 0) return
        val text = draft.trimStart()
        sentences.setText(text)
        val end = sentences.next()
        if (end in 1 until text.length && text.substring(end).isNotBlank()) {
            val sentence = text.substring(0, end).trimEnd()
            if (sentence.length >= 24 && enqueue(sentence)) queuedCharacters = end
        }
    }

    fun finish(answer: String): Boolean {
        val remainder = answer.trimStart().drop(queuedCharacters).trim()
        return if (remainder.isEmpty()) queuedCharacters > 0 else enqueue(remainder)
    }
}
