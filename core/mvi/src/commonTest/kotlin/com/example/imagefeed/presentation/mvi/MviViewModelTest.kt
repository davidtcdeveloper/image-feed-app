package com.example.imagefeed.presentation.mvi

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private data class TestState(
    val count: Int = 0,
) : UiState

private sealed interface TestIntent : UiIntent {
    data object Increment : TestIntent

    data class TriggerEffect(
        val message: String,
    ) : TestIntent
}

private sealed interface TestEffect : UiEffect {
    data class Message(
        val text: String,
    ) : TestEffect
}

private class ConcreteTestViewModel : MviViewModel<TestState, TestIntent, TestEffect>(TestState()) {
    var cleared = false

    override fun dispatch(intent: TestIntent) {
        when (intent) {
            is TestIntent.Increment -> updateState { it.copy(count = it.count + 1) }
            is TestIntent.TriggerEffect -> sendEffect(TestEffect.Message(intent.message))
        }
    }

    override fun teardown() {
        super.teardown()
        cleared = true
    }
}

class MviViewModelTest {
    @Test
    fun initialStateIsConfiguredCorrectly() {
        val viewModel = ConcreteTestViewModel()
        assertEquals(0, viewModel.state.value.count)
    }

    @Test
    fun dispatchUpdatesStateAtomically() {
        val viewModel = ConcreteTestViewModel()
        viewModel.dispatch(TestIntent.Increment)
        assertEquals(1, viewModel.state.value.count)
        viewModel.dispatch(TestIntent.Increment)
        assertEquals(2, viewModel.state.value.count)
    }

    @Test
    fun sendEffectEmitsThroughChannel() =
        runTest {
            val viewModel = ConcreteTestViewModel()
            viewModel.dispatch(TestIntent.TriggerEffect("Hello MVI"))
            val effect = viewModel.effects.first()
            assertTrue(effect is TestEffect.Message)
            assertEquals("Hello MVI", effect.text)
        }

    @Test
    fun teardownInvokesTeardownHook() {
        val viewModel = ConcreteTestViewModel()
        viewModel.clear()
        assertTrue(viewModel.cleared)
    }

    @Test
    fun sealedStateTransitionsPreserveStructuralConflation() =
        runTest {
            val viewModel = SealedViewModel()
            val emissions = mutableListOf<SealedState>()
            val job =
                backgroundScope.launch {
                    viewModel.state.collect { emissions.add(it) }
                }
            yield()

            viewModel.dispatch(SealedIntent.SetState(SealedState.Content(count = 1)))
            yield()
            viewModel.dispatch(SealedIntent.SetState(SealedState.Content(count = 1)))
            yield()
            viewModel.dispatch(SealedIntent.SetState(SealedState.Content(count = 2)))
            yield()
            viewModel.dispatch(SealedIntent.SetState(SealedState.Error))
            yield()
            viewModel.dispatch(SealedIntent.SetState(SealedState.Error))
            yield()

            job.cancel()
            assertEquals(
                listOf(
                    SealedState.Loading,
                    SealedState.Content(count = 1),
                    SealedState.Content(count = 2),
                    SealedState.Error,
                ),
                emissions,
            )
        }

    @Test
    fun updateStateIfTransformsMatchingBranch() {
        val viewModel = SealedViewModel()
        viewModel.dispatch(SealedIntent.SetState(SealedState.Content(count = 2)))
        viewModel.dispatch(SealedIntent.IncrementIfContent(delta = 3))

        val state = assertIs<SealedState.Content>(viewModel.state.value)
        assertEquals(5, state.count)
    }

    @Test
    fun updateStateIfIsNoOpWhenBranchDoesNotMatch() {
        val viewModel = SealedViewModel()
        assertIs<SealedState.Loading>(viewModel.state.value)

        viewModel.dispatch(SealedIntent.IncrementIfContent(delta = 3))
        assertIs<SealedState.Loading>(viewModel.state.value)

        viewModel.dispatch(SealedIntent.SetState(SealedState.Error))
        viewModel.dispatch(SealedIntent.IncrementIfContent(delta = 3))
        assertIs<SealedState.Error>(viewModel.state.value)
    }
}

private sealed interface SealedState : UiState {
    data object Loading : SealedState

    data class Content(
        val count: Int,
    ) : SealedState

    data object Error : SealedState
}

private sealed interface SealedIntent : UiIntent {
    data class SetState(
        val state: SealedState,
    ) : SealedIntent

    data class IncrementIfContent(
        val delta: Int,
    ) : SealedIntent
}

private class SealedViewModel : MviViewModel<SealedState, SealedIntent, TestEffect>(SealedState.Loading) {
    override fun dispatch(intent: SealedIntent) {
        when (intent) {
            is SealedIntent.SetState -> updateState { intent.state }
            is SealedIntent.IncrementIfContent -> {
                updateStateIf<SealedState.Content> { it.copy(count = it.count + intent.delta) }
            }
        }
    }
}
