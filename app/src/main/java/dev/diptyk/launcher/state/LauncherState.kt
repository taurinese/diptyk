package dev.diptyk.launcher.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class StudioZone {
    TV,
    SHELF,
    PC,
}

data class UiState(
    val activeZone: StudioZone = StudioZone.SHELF,
    val activeConsoleId: String = "gc",
    val secondaryDisplayConnected: Boolean = false,
)

class LauncherState(initial: UiState = UiState()) {
    private val _uiState = MutableStateFlow(initial)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    fun selectZone(zone: StudioZone) {
        _uiState.update { it.copy(activeZone = zone) }
    }

    fun cycleZone(delta: Int) {
        val zones = StudioZone.entries
        _uiState.update { current ->
            val nextIdx = Math.floorMod(current.activeZone.ordinal + delta, zones.size)
            current.copy(activeZone = zones[nextIdx])
        }
    }

    fun selectConsole(consoleId: String) {
        val trimmed = consoleId.trim()
        if (trimmed.isEmpty()) return
        _uiState.update { it.copy(activeConsoleId = trimmed) }
    }

    fun setSecondaryDisplayConnected(connected: Boolean) {
        _uiState.update { it.copy(secondaryDisplayConnected = connected) }
    }
}
