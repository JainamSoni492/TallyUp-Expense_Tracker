package com.example.tallyup.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which data the app screens show: the real data after a fingerprint unlock of the phone, otherwise a small demo.
 * See [UnlockDetector] for how the unlock method is found out. Only the app screens are switched: the island
 * bridge, quick entry and the notification always write to the real data (TallyApp.realDb).
 */
object Vault {
    enum class State { CHECKING, REAL, DEMO }

    private val _state = MutableStateFlow(State.REAL)
    val state: StateFlow<State> = _state.asStateFlow()

    /** True once this process has decided real/demo at least once. */
    @Volatile var decided = false; private set

    /** While the fingerprint is pending nothing is shown, and the demo database is the safe default. */
    val showingDemo: Boolean get() = _state.value != State.REAL

    fun set(s: State) {
        if (s != State.CHECKING) decided = true
        _state.value = s
    }
}
