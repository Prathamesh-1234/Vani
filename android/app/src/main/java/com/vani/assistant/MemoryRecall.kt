package com.vani.assistant

import java.util.Locale

private val explicitRecall = Regex(
    """^(?:what do you remember|show (?:me )?my (?:saved )?(?:memories|notes))(?: about (.+))?$""",
    RegexOption.IGNORE_CASE,
)
private val topicRecall = Regex("""^(?:recall|find (?:my )?(?:saved )?(?:memories|notes) about) (.+)$""", RegexOption.IGNORE_CASE)
private val personalRecall = Regex("""^(?:what(?:'s| is| was| are| were)|where (?:is|was|are|were)|when (?:is|was|are|were)) my (.+)$""", RegexOption.IGNORE_CASE)
private val itemLocation = Regex("""^where did I (?:put|leave|keep|store) (?:my|the) (.+)$""", RegexOption.IGNORE_CASE)
private val words = Regex("""[\p{L}\p{N}]+""")
private val filler = setOf("the", "and", "for", "that", "about", "remember", "saved", "find", "what", "your", "from")

internal fun memoryRequest(question: String): InformationRequest.Recall? {
    val plain = question.trim().trimEnd('?', '.', '!')
    explicitRecall.matchEntire(plain)?.let {
        return InformationRequest.Recall(it.groupValues[1].trim().ifEmpty { null })
    }
    topicRecall.matchEntire(plain)?.let { return InformationRequest.Recall(it.groupValues[1].trim()) }
    itemLocation.matchEntire(plain)?.let { return InformationRequest.Recall(it.groupValues[1].trim(), question) }
    personalRecall.matchEntire(plain)?.let { return InformationRequest.Recall(it.groupValues[1].trim(), question) }
    return null
}

internal fun recalledMemories(notes: List<SavedMemory>, topic: String?, personal: Boolean = false): List<SavedMemory> {
    if (topic == null) return notes.take(3)
    val query = tokens(topic)
    if (query.isEmpty()) return emptyList()
    val matches = notes.mapNotNull { note ->
        val overlap = query.intersect(tokens(note.text)).size
        val minimum = if (personal && query.size > 1) 2 else 1
        if (overlap >= minimum) note to overlap else null
    }
    return matches.sortedByDescending { it.second }.take(3).map { it.first }
}

private fun tokens(text: String): Set<String> = words.findAll(text.lowercase(Locale.ROOT))
    .map { it.value }
    .filter { it.length >= 2 && it !in filler }
    .toSet()

internal fun formatMemories(notes: List<SavedMemory>): String = when (notes.size) {
    0 -> "I couldn’t find a matching saved memory."
    1 -> notes.single().text
    else -> notes.mapIndexed { index, note -> "${index + 1}. ${note.text}" }.joinToString("\n\n")
}
