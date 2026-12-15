import Darwin
import Foundation
import Shared

enum McpHeadlessRunner {
    static func run() -> Int32 {
        _ = Darwin.signal(SIGPIPE, SIG_IGN)
        let protocolFd = PosixStdioTransport.isolateStdoutToStderr()
        guard protocolFd >= 0 else {
            let message = "Failed to isolate stdout for MCP transport.\n"
            _ = message.withCString { cString in
                Darwin.write(STDERR_FILENO, cString, strlen(cString))
            }
            return 1
        }
        let transport = PosixStdioTransport(
            inputFd: STDIN_FILENO,
            outputFd: protocolFd,
            closeOutputOnDeinit: true)
        return run(transport: transport, installTerminationSignals: true)
    }

    static func run(
        transport: McpTransportBridge,
        installTerminationSignals: Bool = false) -> Int32
    {
        _ = Darwin.signal(SIGPIPE, SIG_IGN)
        let semaphore = DispatchSemaphore(value: 0)
        let exitCodeBox = ExitCodeBox()
        let transportBox = UncheckedTransportBox(value: transport)

        let task = Task.detached(priority: .userInitiated) {
            defer { semaphore.signal() }
            do {
                let result = try await McpServerBridge.shared.run(transport: transportBox.value)
                exitCodeBox.set(result)
            } catch is CancellationError {
                exitCodeBox.set(0)
            } catch {
                let message = "MCP server terminated with error: \(error)\n"
                if let data = message.data(using: .utf8) {
                    FileHandle.standardError.write(data)
                }
                exitCodeBox.set(1)
            }
        }

        var signalSources: [DispatchSourceSignal] = []
        if installTerminationSignals {
            let signalQueue = DispatchQueue(label: "com.example.imagefeed.mcp.signals")
            for sig in [SIGINT, SIGTERM] {
                _ = Darwin.signal(sig, SIG_IGN)
                let source = DispatchSource.makeSignalSource(signal: sig, queue: signalQueue)
                source.setEventHandler {
                    task.cancel()
                    transportBox.value.cancel()
                }
                source.resume()
                signalSources.append(source)
            }
        }

        semaphore.wait()
        for source in signalSources {
            source.cancel()
        }
        return exitCodeBox.get()
    }
}

private struct UncheckedTransportBox: @unchecked Sendable {
    let value: McpTransportBridge
}

private final class ExitCodeBox: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Int32 = 0

    func set(_ newValue: Int32) {
        lock.lock()
        value = newValue
        lock.unlock()
    }

    func get() -> Int32 {
        lock.lock()
        defer { lock.unlock() }
        return value
    }
}
