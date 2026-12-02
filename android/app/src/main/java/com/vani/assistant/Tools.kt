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
    private val number = """([+-]?(?:\d+(?:\.\d+)?|\.\d+))"""
    private val expression = Regex(
        """^(?:what(?:'s| is)\s+|calculate\s+)?$number\s*(%\s*of|percent\s+of|plus|minus|times|multiplied\s+by|divided\s+by|[+\-*/×÷])\s*$number\s*\??$""",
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
        return executor.execute(ToolRequest.Calculate(Calculation(left.toBigDecimal(), operation, right.toBigDecimal())))
    }
}
