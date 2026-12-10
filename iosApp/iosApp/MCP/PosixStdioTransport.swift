import Darwin
import Foundation
import Shared

typealias McpTransportBridge = ExportedKotlinPackages.com.example.imagefeed.agent.McpTransportBridge
typealias McpInboundFrame = ExportedKotlinPackages.com.example.imagefeed.agent.McpInboundFrame

final class PosixStdioTransport: McpTransportBridge, @unchecked Sendable {
    private let inputFd: Int32
    private let outputFd: Int32
    private let closeOutputOnDeinit: Bool
    private let readLock = NSLock()
    private let writeLock = NSLock()
    private var readBuffer = Data()
    private var reachedEof = false

    init(
        inputFd: Int32 = STDIN_FILENO,
        outputFd: Int32,
        closeOutputOnDeinit: Bool = false)
    {
        self.inputFd = inputFd
        self.outputFd = outputFd
        self.closeOutputOnDeinit = closeOutputOnDeinit
        super.init()
    }

    deinit {
        if closeOutputOnDeinit, outputFd >= 0 {
            Darwin.close(outputFd)
        }
    }

    /// Duplicates `STDOUT_FILENO` to a dedicated protocol file descriptor and redirects
    /// `STDOUT_FILENO` to `STDERR_FILENO` so stray `print()` / `NSLog` / C logs cannot corrupt NDJSON.
    static func isolateStdoutToStderr() -> Int32 {
        Darwin.fflush(Darwin.stdout)
        let protocolFd = Darwin.dup(STDOUT_FILENO)
        if protocolFd >= 0 {
            _ = Darwin.dup2(STDERR_FILENO, STDOUT_FILENO)
        }
        return protocolFd
    }

    override func readNextFrame() -> McpInboundFrame {
        readLock.lock()
        defer { readLock.unlock() }

        while true {
            if let newlineIndex = readBuffer.firstIndex(of: 0x0A) {
                let lineData = readBuffer.subdata(in: readBuffer.startIndex..<newlineIndex)
                readBuffer.removeSubrange(readBuffer.startIndex...newlineIndex)
                return McpInboundFrame.Line(text: decodeTrimmedLine(lineData))
            }

            if reachedEof {
                if !readBuffer.isEmpty {
                    let lineData = readBuffer
                    readBuffer.removeAll(keepingCapacity: false)
                    return McpInboundFrame.Line(text: decodeTrimmedLine(lineData))
                }
                return McpInboundFrame.EndOfStream.shared
            }

            var chunk = [UInt8](repeating: 0, count: 4096)
            let bytesRead = chunk.withUnsafeMutableBytes { rawBuffer -> Int in
                guard let baseAddress = rawBuffer.baseAddress else { return -1 }
                while true {
                    let count = Darwin.read(inputFd, baseAddress, rawBuffer.count)
                    if count < 0, Darwin.errno == EINTR {
                        continue
                    }
                    return count
                }
            }

            if bytesRead > 0 {
                readBuffer.append(contentsOf: chunk[0..<bytesRead])
            } else {
                reachedEof = true
            }
        }
    }

    override func writeFrame(line: String) {
        let framed = line.hasSuffix("\n") ? line : "\(line)\n"
        let bytes = Array(framed.utf8)
        guard !bytes.isEmpty else { return }

        writeLock.lock()
        defer { writeLock.unlock() }

        var offset = 0
        while offset < bytes.count {
            let written = bytes.withUnsafeBytes { rawBuffer -> Int in
                guard let baseAddress = rawBuffer.baseAddress else { return -1 }
                return Darwin.write(outputFd, baseAddress.advanced(by: offset), bytes.count - offset)
            }
            if written > 0 {
                offset += written
            } else if written < 0, Darwin.errno == EINTR {
                continue
            } else {
                break
            }
        }
    }

    private func decodeTrimmedLine(_ data: Data) -> String {
        var trimmed = data
        if trimmed.last == 0x0D {
            trimmed.removeLast()
        }
        return String(data: trimmed, encoding: .utf8) ?? ""
    }
}
