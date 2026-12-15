import Foundation

@MainActor
final class MviObservation {
    private nonisolated(unsafe) var stateTask: Task<Void, Never>?
    private nonisolated(unsafe) var effectsTask: Task<Void, Never>?

    init<Owner: AnyObject, State, Effect>(
        owner: Owner,
        initialRawState: Any?,
        stateSequence: @escaping @MainActor () -> some AsyncSequence,
        effectsSequence: @escaping @MainActor () -> some AsyncSequence,
        applyState: @escaping @MainActor (Owner, State) -> Void,
        handleEffect: @escaping @MainActor (Owner, Effect) -> Void)
    {
        if let initialState = initialRawState as? State {
            applyState(owner, initialState)
        } else {
            assertionFailure("Expected initial state of type \(State.self), got \(String(describing: initialRawState))")
        }

        self.stateTask = Task { @MainActor [weak owner] in
            do {
                for try await rawState in stateSequence() {
                    guard !Task.isCancelled, let owner else { break }
                    guard let state = rawState as? State else {
                        assertionFailure("Expected state of type \(State.self), got \(type(of: rawState))")
                        continue
                    }
                    applyState(owner, state)
                }
            } catch {}
        }

        self.effectsTask = Task { @MainActor [weak owner] in
            do {
                for try await rawEffect in effectsSequence() {
                    guard !Task.isCancelled, let owner else { break }
                    guard let effect = rawEffect as? Effect else {
                        assertionFailure("Expected effect of type \(Effect.self), got \(type(of: rawEffect))")
                        continue
                    }
                    handleEffect(owner, effect)
                }
            } catch {}
        }
    }

    nonisolated func cancel() {
        stateTask?.cancel()
        effectsTask?.cancel()
    }

    deinit {
        cancel()
    }
}
