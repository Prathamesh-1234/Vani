package com.vani.assistant

data class CommunicationRoute(val id: Int, val label: String, val isHeadset: Boolean)

interface CommunicationRoutes {
    fun available(): List<CommunicationRoute>
    fun select(id: Int): Boolean
    fun clear()
}

sealed interface RouteState {
    data object Idle : RouteState
    data class Selecting(val route: CommunicationRoute) : RouteState
    data class Active(val route: CommunicationRoute) : RouteState
    data object PhoneFallbackRequired : RouteState
}

/** A route request becomes active only when Android confirms the selected endpoint. */
class RouteController(
    private val routes: CommunicationRoutes,
    private val onChanged: (RouteState) -> Unit,
) {
    var state: RouteState = RouteState.Idle
        private set

    fun selectHeadset(id: Int) {
        clearSelection()
        val route = routes.available().firstOrNull { it.id == id && it.isHeadset }
        if (route == null) {
            update(RouteState.PhoneFallbackRequired)
            return
        }
        update(RouteState.Selecting(route))
        if (!routes.select(route.id)) selectionFailed()
    }

    fun routeChanged(id: Int?) {
        when (val current = state) {
            is RouteState.Selecting -> when {
                id == current.route.id -> update(RouteState.Active(current.route))
                routes.available().none { it.id == current.route.id } -> selectionFailed()
            }
            is RouteState.Active -> if (id != current.route.id) selectionFailed()
            else -> Unit
        }
    }

    fun routeLost() {
        if (state is RouteState.Selecting || state is RouteState.Active) selectionFailed()
    }

    fun selectionTimedOut() {
        if (state is RouteState.Selecting) selectionFailed()
    }

    fun stop() {
        clearSelection()
        update(RouteState.Idle)
    }

    private fun clearSelection() {
        if (state is RouteState.Selecting || state is RouteState.Active) {
            state = RouteState.Idle
            routes.clear()
        }
    }

    private fun selectionFailed() {
        clearSelection()
        update(RouteState.PhoneFallbackRequired)
    }

    private fun update(next: RouteState) {
        if (state == next) return
        state = next
        onChanged(next)
    }
}

internal data class HeadsetInput(val id: Int, val address: String)

internal fun selectHeadsetInput(outputAddress: String, inputs: List<HeadsetInput>): Int? {
    if (outputAddress.isEmpty()) return inputs.singleOrNull()?.id
    val addressed = inputs.filter { it.address == outputAddress }
    if (addressed.isNotEmpty()) return addressed.singleOrNull()?.id
    return inputs.singleOrNull()?.takeIf { it.address.isEmpty() }?.id
}