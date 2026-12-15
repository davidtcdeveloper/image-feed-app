import Darwin
import Foundation
import Shared

typealias McpTransportBridge = ExportedKotlinPackages.com.example.imagefeed.agent.McpTransportBridge
typealias McpInboundFrame = ExportedKotlinPackages.com.example.imagefeed.agent.McpInboundFrame

final class PosixStdioTransport: McpTransportBridge, @unchecked Sendable {
    static let defaultMaxLineBytes = 1048576

    private let inputFd: Int32
    private let outputFd: Int32
    private let closeOutputOnDeinit: Bool
    private let maxLineBytes: Int
    private let wakeupReadFd: Int32
    private let wakeupWriteFd: Int32
    private let readLock = NSLock()
    private let writeLock = NSLock()
    private let cancelLock = NSLock()
    private var readBuffer = Data()
    private var reachedEof = false
    private var discardingOversizedLine = false
    private var isCancelled = false

    init(
        inputFd: Int32 = STDIN_FILENO,
        outputFd: Int32,
        closeOutputOnDeinit: Bool = false,
        maxLineBytes: Int = PosixStdioTransport.defaultMaxLineBytes)
    {
        self.inputFd = inputFd
        self.outputFd = outputFd
        self.closeOutputOnDeinit = closeOutputOnDeinit
        self.maxLineBytes = max(1, maxLineBytes)

        var pipeFds: [Int32] = [-1, -1]
        if Darwin.pipe(&pipeFds) == 0 {
            Self.configureWakeupFd(pipeFds[0])
            Self.configureWakeupFd(pipeFds[1])
            self.wakeupReadFd = pipeFds[0]
            self.wakeupWriteFd = pipeFds[1]
        } else {
            self.wakeupReadFd = -1
            self.wakeupWriteFd = -1
        }
        super.init()
    }

    deinit {
        if closeOutputOnDeinit, outputFd >= 0 {
            Darwin.close(outputFd)
        }
        if wakeupReadFd >= 0 {
            Darwin.close(wakeupReadFd)
        }
        if wakeupWriteFd >= 0 {
            Darwin.close(wakeupWriteFd)
        }
    }

    /// Duplicates `STDOUT_FILENO` to a dedicated protocol file descriptor with `FD_CLOEXEC`
    /// and redirects `STDOUT_FILENO` to `STDERR_FILENO` so stray logs cannot corrupt NDJSON.
    static func isolateStdoutToStderr() -> Int32 {
        Darwin.fflush(Darwin.stdout)
        let protocolFd = Darwin.dup(STDOUT_FILENO)
        if protocolFd >= 0 {
            let flags = Darwin.fcntl(protocolFd, F_GETFD)
            if flags >= 0 {
                _ = Darwin.fcntl(protocolFd, F_SETFD, flags | FD_CLOEXEC)
            }
            _ = Darwin.dup2(STDERR_FILENO, STDOUT_FILENO)
        }
        return protocolFd
    }

    override func cancel() {
        cancelLock.lock()
        let alreadyCancelled = isCancelled
        isCancelled = true
        cancelLock.unlock()

        if !alreadyCancelled, wakeupWriteFd >= 0 {
            var signalByte: UInt8 = 1
            _ = Darwin.write(wakeupWriteFd, &signalByte, 1)
        }
    }

    override func readNextFrame() -> McpInboundFrame {
        readLock.lock()
        defer { readLock.unlock() }

        while true {
            if checkCancelled() {
                return McpInboundFrame.EndOfStream.shared
            }
            if let buffered = nextBufferedFrame() {
                return buffered
            }
            if let pollError = waitForInputOrCancellation() {
                return pollError
            }
            if checkCancelled() {
                return McpInboundFrame.EndOfStream.shared
            }
            if let readFrame = readNextChunk() {
                return readFrame
            }
        }
    }

    private func nextBufferedFrame() -> McpInboundFrame? {
        if !discardingOversizedLine, let newlineIndex = readBuffer.firstIndex(of: 0x0A) {
            let lineData = readBuffer.subdata(in: readBuffer.startIndex..<newlineIndex)
            readBuffer.removeSubrange(readBuffer.startIndex...newlineIndex)
            if lineData.count > maxLineBytes {
                return McpInboundFrame.OversizedLine(maxBytes: Int32(clamping: maxLineBytes))
            }
            return decodeTrimmedLine(lineData)
        }

        if !discardingOversizedLine, readBuffer.count > maxLineBytes {
            readBuffer.removeAll(keepingCapacity: false)
            discardingOversizedLine = true
        }

        guard reachedEof else { return nil }

        if discardingOversizedLine {
            discardingOversizedLine = false
            return McpInboundFrame.OversizedLine(maxBytes: Int32(clamping: maxLineBytes))
        }
        if !readBuffer.isEmpty {
            let lineData = readBuffer
            readBuffer.removeAll(keepingCapacity: false)
            if lineData.count > maxLineBytes {
                return McpInboundFrame.OversizedLine(maxBytes: Int32(clamping: maxLineBytes))
            }
            return decodeTrimmedLine(lineData)
        }
        return McpInboundFrame.EndOfStream.shared
    }

    private func readNextChunk() -> McpInboundFrame? {
        var chunk = [UInt8](repeating: 0, count: 4096)
        let (bytesRead, readErrno) = chunk.withUnsafeMutableBytes { rawBuffer -> (Int, Int32) in
            guard let baseAddress = rawBuffer.baseAddress else { return (-1, EINVAL) }
            let count = Darwin.read(inputFd, baseAddress, rawBuffer.count)
            return (count, Darwin.errno)
        }

        if bytesRead > 0 {
            if discardingOversizedLine {
                if let newlineOffset = chunk[0..<bytesRead].firstIndex(of: 0x0A) {
                    let remainingStart = newlineOffset + 1
                    if remainingStart < bytesRead {
                        readBuffer.append(contentsOf: chunk[remainingStart..<bytesRead])
                    }
                    discardingOversizedLine = false
                    return McpInboundFrame.OversizedLine(maxBytes: Int32(clamping: maxLineBytes))
                }
            } else {
                readBuffer.append(contentsOf: chunk[0..<bytesRead])
            }
            return nil
        }
        if bytesRead == 0 {
            reachedEof = true
            return nil
        }
        if readErrno == EINTR || readErrno == EAGAIN {
            return nil
        }
        let message = String(cString: Darwin.strerror(readErrno))
        return McpInboundFrame.ReadError(
            message: "POSIX read failed (errno=\(readErrno)): \(message)")
    }

    override func writeFrame(line: String) -> Bool {
        let framed = line.hasSuffix("\n") ? line : "\(line)\n"
        let bytes = Array(framed.utf8)
        guard !bytes.isEmpty else { return true }

        writeLock.lock()
        defer { writeLock.unlock() }

        var offset = 0
        while offset < bytes.count {
            let (written, writeErrno) = bytes.withUnsafeBytes { rawBuffer -> (Int, Int32) in
                guard let baseAddress = rawBuffer.baseAddress else { return (-1, EINVAL) }
                let count = Darwin.write(outputFd, baseAddress.advanced(by: offset), bytes.count - offset)
                return (count, Darwin.errno)
            }
            if written > 0 {
                offset += written
            } else if written < 0, writeErrno == EINTR {
                continue
            } else {
                return false
            }
        }
        return true
    }

    private func waitForInputOrCancellation() -> McpInboundFrame? {
        guard inputFd >= 0 else {
            return McpInboundFrame.ReadError(message: "Invalid input file descriptor (fd=\(inputFd))")
        }
        while true {
            if checkCancelled() {
                return McpInboundFrame.EndOfStream.shared
            }
            var fds = [
                pollfd(fd: inputFd, events: Int16(POLLIN), revents: 0),
                pollfd(fd: wakeupReadFd, events: Int16(POLLIN), revents: 0),
            ]
            let count: nfds_t = wakeupReadFd >= 0 ? 2 : 1
            let pollResult = Darwin.poll(&fds, count, -1)
            let pollErrno = Darwin.errno

            if pollResult < 0 {
                if pollErrno == EINTR {
                    continue
                }
                let message = String(cString: Darwin.strerror(pollErrno))
                return McpInboundFrame.ReadError(
                    message: "POSIX poll failed (errno=\(pollErrno)): \(message)")
            }
            if wakeupReadFd >= 0, (fds[1].revents & Int16(POLLIN)) != 0 {
                return McpInboundFrame.EndOfStream.shared
            }
            if (fds[0].revents & Int16(POLLNVAL)) != 0 {
                return McpInboundFrame.ReadError(message: "Invalid input file descriptor")
            }
            return nil
        }
    }

    private func checkCancelled() -> Bool {
        cancelLock.lock()
        defer { cancelLock.unlock() }
        return isCancelled
    }

    private func decodeTrimmedLine(_ data: Data) -> McpInboundFrame {
        var trimmed = data
        if trimmed.last == 0x0D {
            trimmed.removeLast()
        }
        guard let decoded = String(data: trimmed, encoding: .utf8) else {
            return McpInboundFrame.InvalidEncoding.shared
        }
        return McpInboundFrame.Line(text: decoded)
    }

    private static func configureWakeupFd(_ fd: Int32) {
        let fdFlags = Darwin.fcntl(fd, F_GETFD)
        if fdFlags >= 0 {
            _ = Darwin.fcntl(fd, F_SETFD, fdFlags | FD_CLOEXEC)
        }
        let statusFlags = Darwin.fcntl(fd, F_GETFL)
        if statusFlags >= 0 {
            _ = Darwin.fcntl(fd, F_SETFL, statusFlags | O_NONBLOCK)
        }
    }
}
