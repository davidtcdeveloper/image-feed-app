package com.example.imagefeed.presentation.mvi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Base ViewModel implementing the Model-View-Intent (MVI) / Unidirectional Data Flow (UDF) pattern.
 *
 * @param S The immutable screen state type implementing [UiState].
 * @param I The user action/intent type implementing [UiIntent].
 * @param E The one-off side effect type implementing [UiEffect].
 */
@Suppress("unused")
abstract class MviViewModel<S : UiState, I : UiIntent, E : UiEffect>(
    initialState: S,
) : ViewModel() {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<S> = _state.asStateFlow()

    private val _effects = Channel<E>(Channel.BUFFERED)
    val effects: Flow<E> = _effects.receiveAsFlow()

    /**
     * Dispatches a user intent to be processed by the ViewModel.
     */
    abstract fun dispatch(intent: I)

    /**
     * Atomically updates the current UI state.
     */
    protected fun updateState(transform: (S) -> S) {
        _state.update(transform)
    }

    @PublishedApi
    internal fun updateStateRaw(transform: (S) -> S) {
        _state.update(transform)
    }

    /**
     * Atomically updates the current UI state only when it is an instance of [T], leaving
     * other branches unchanged.
     *
     * **Guardrail:** Never use [updateStateIf] for orthogonal reactive streams (such as
     * `PhotoDetailsViewModel.observeFavoriteStatus()`) that must still apply when the screen
     * transitions out of a specific branch, as non-matching updates are silently dropped.
     */
    protected inline fun <reified T : S> updateStateIf(crossinline transform: (T) -> S) {
        updateStateRaw { current ->
            if (current is T) transform(current) else current
        }
    }

    /**
     * Emits a one-off side effect into the buffered effect channel.
     */
    protected fun sendEffect(effect: E) {
        viewModelScope.launch {
            _effects.send(effect)
        }
    }

    /**
     * Deterministic teardown hook callable from Darwin runtimes (`deinit`) or test harnesses.
     */
    open fun teardown() {
        // Can be overridden by subclasses for additional cleanup
    }

    fun clear() {
        viewModelScope.cancel()
        _effects.close()
        teardown()
    }

    override fun onCleared() {
        super.onCleared()
        _effects.close()
        teardown()
    }
}
