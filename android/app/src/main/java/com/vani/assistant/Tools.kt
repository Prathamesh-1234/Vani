package com.vani.assistant

import java.math.BigDecimal
import java.math.MathContext

enum class Operation { Add, Subtract, Multiply, Divide, PercentOf }

data class Calculation(val left: BigDecimal, val operation: Operation, val right: BigDecimal)

sealed interface ToolRequest {
    data class Calculate(val calculation: Calculation) : ToolRequest
    data class SaveCalendar(val eventTitle: String, val startEpochMillis: Long) : ToolRequest
}

sealed interface ToolResult {
    data class Answer(val display: String, val spoken: String = display) : ToolResult
    data class Rejected(val reason: String) : ToolResult
    data object ConfirmationRequired : ToolResult
}

data class Access(
    val unlocked: Boolean = false,
    val canWriteCalendar: Boolean = false,
)

data class ConfirmedAction(val actionId: String, val request: ToolRequest.SaveCalendar)

/** Serializes execution and deduplicates calendar writes within this instance. */
class ToolExecutor(
    private val saveCalendar: ((String, ToolRequest.SaveCalendar) -> ToolResult)? = null,
) {
    private val completed = mutableMapOf<String, Pair<ToolRequest.SaveCalendar, ToolResult.Answer>>()

    fun capabilities(access: Access): Set<String> = buildSet {
        add("calculator")
        if (calendarAvailable(access)) add("calendar.write")
    }

    @Synchronized
    fun execute(
        request: ToolRequest,
        access: Access = Access(),
        actionId: String = "",
        confirmation: ConfirmedAction? = null,
    ): ToolResult = when (request) {
        is ToolRequest.Calculate -> calculate(request.calculation)
        is ToolRequest.SaveCalendar -> executeCalendar(request, access, actionId, confirmation)
    }

    private fun calendarAvailable(access: Access): Boolean =
        saveCalendar != null && access.unlocked && access.canWriteCalendar

    private fun executeCalendar(
        request: ToolRequest.SaveCalendar,
        access: Access,
        actionId: String,
        confirmation: ConfirmedAction?,
    ): ToolResult {
        val save = saveCalendar ?: return ToolResult.Rejected("Calendar is unavailable.")
        if (!calendarAvailable(access)) return ToolResult.Rejected("Calendar access required.")
        if (request.eventTitle.isBlank() || request.startEpochMillis <= 0 || actionId.isBlank()) {
            return ToolResult.Rejected("Event details are incomplete.")
        }
        if (confirmation != ConfirmedAction(actionId, request)) return ToolResult.ConfirmationRequired
        completed[actionId]?.let { (previous, result) ->
            return if (previous == request) result else ToolResult.Rejected("Action ID already used.")
        }
        return save(actionId, request).also { result ->
            if (result is ToolResult.Answer) completed[actionId] = request to result
        }
    }

    private fun calculate(calculation: Calculation): ToolResult {
        val (left, operation, right) = calculation
        val value = when (operation) {
            Operation.Add -> left + right
            Operation.Subtract -> left - right
            Operation.Multiply -> left * right
            Operation.Divide -> {
                if (right.signum() == 0) return ToolResult.Rejected("Cannot divide by zero.")
                left.divide(right, MathContext.DECIMAL128)
            }
            Operation.PercentOf -> (left * right).movePointLeft(2)
        }
        return ToolResult.Answer(value.stripTrailingZeros().toPlainString())
    }
}

class CalculatorRouter(private val executor: ToolExecutor = ToolExecutor()) {
    private val number = """([+-]?(?:\d+(?:\.\d+)?|\.\d+)|[a-z]+(?:[ -]+[a-z]+)*?)"""
    private val expression = Regex(
        """^(?:what(?:'s| is)\s+|calculate\s+)?$number\s*(%\s*of|per\s*cent\s+of|plus|minus|times|multiplied\s+by|divided\s+by|[+*/×÷]|(?<![a-z])-|-(?![a-z]))\s*$number\s*\??$""",
        RegexOption.IGNORE_CASE,
    )

    fun answer(input: String): ToolResult = tryAnswer(input)
        ?: ToolResult.Rejected("Enter a calculation such as 18% of 740 or 12 / 3.")

    fun tryAnswer(input: String): ToolResult? {
        val match = if (input.length <= 160) expression.matchEntire(input.trim()) else null
        if (match == null) return null
        val (left, operator, right) = match.destructured
        val operation = when (operator.lowercase().replace(Regex("\\s+"), " ")) {
            "+", "plus" -> Operation.Add
            "-", "minus" -> Operation.Subtract
            "*", "×", "times", "multiplied by" -> Operation.Multiply
            "/", "÷", "divided by" -> Operation.Divide
            else -> Operation.PercentOf
        }
        val leftValue = parseOperand(left) ?: return null
        val rightValue = parseOperand(right) ?: return null
        return executor.execute(ToolRequest.Calculate(Calculation(leftValue, operation, rightValue)))
    }

    private fun parseOperand(raw: String): BigDecimal? {
        raw.toBigDecimalOrNull()?.let { return it }
        val words = raw.lowercase().split(Regex("[ -]+"))
        if (words.getOrNull(1) != "hundred") {
            return parseUnderHundred(words)?.toBigDecimal()
        }
        val hundreds = smallNumbers.indexOf(words.first())
        if (hundreds !in 1..9) return null
        val remainder = words.drop(2)
        if (remainder.isEmpty()) return (hundreds * 100).toBigDecimal()
        val tail = if (remainder.first() == "and") remainder.drop(1) else remainder
        val units = parseUnderHundred(tail)?.takeIf { it > 0 } ?: return null
        return (hundreds * 100 + units).toBigDecimal()
    }

    private fun parseUnderHundred(words: List<String>): Int? {
        if (words.size == 1) {
            val word = words.first()
            val small = smallNumbers.indexOf(word)
            if (small >= 0) return small
            return tens.indexOf(word).takeIf { it >= 0 }?.let { (it + 2) * 10 }
        }
        if (words.size != 2) return null
        val ten = tens.indexOf(words[0])
        val unit = smallNumbers.indexOf(words[1])
        return if (ten >= 0 && unit in 1..9) (ten + 2) * 10 + unit else null
    }

    private companion object {
        val smallNumbers = listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen",
        )
        val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    }
}
