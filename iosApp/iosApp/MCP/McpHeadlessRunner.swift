import Darwin
import Foundation
import Shared

private typealias McpServerBridge = ExportedKotlinPackages.com.example.imagefeed.agent.McpServerBridge

enum McpHeadlessRunner {
    static func run() -> Int32 {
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
        return run(transport: transport)
    }

    static func run(transport: McpTransportBridge) -> Int32 {
        let semaphore = DispatchSemaphore(value: 0)
        let exitCodeBox = ExitCodeBox()

        Task.detached(priority: .userInitiated) {
            defer { semaphore.signal() }
            do {
                let result = try await McpServerBridge.shared.run(transport: transport)
                exitCodeBox.set(result)
            } catch {
                let message = "MCP server terminated with error: \(error)\n"
                if let data = message.data(using: .utf8) {
                    FileHandle.standardError.write(data)
                }
                exitCodeBox.set(1)
            }
        }

        semaphore.wait()
        return exitCodeBox.get()
    }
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
