import Darwin
import Foundation
import Shared
import XCTest
#if os(iOS)
@testable import iosApp
#elseif os(macOS)
@testable import macosApp
#endif

final class McpHeadlessTests: XCTestCase {
    func testPosixStdioTransportIsolatesStdoutToStderr() throws {
        let savedStdout = Darwin.dup(STDOUT_FILENO)
        let savedStderr = Darwin.dup(STDERR_FILENO)
        XCTAssertGreaterThanOrEqual(savedStdout, 0)
        XCTAssertGreaterThanOrEqual(savedStderr, 0)

        let protocolPipe = Pipe()
        let stderrPipe = Pipe()
        defer {
            Darwin.fflush(Darwin.stdout)
            _ = Darwin.dup2(savedStdout, STDOUT_FILENO)
            _ = Darwin.dup2(savedStderr, STDERR_FILENO)
            Darwin.close(savedStdout)
            Darwin.close(savedStderr)
        }

        _ = Darwin.dup2(protocolPipe.fileHandleForWriting.fileDescriptor, STDOUT_FILENO)
        _ = Darwin.dup2(stderrPipe.fileHandleForWriting.fileDescriptor, STDERR_FILENO)
        try protocolPipe.fileHandleForWriting.close()
        try stderrPipe.fileHandleForWriting.close()

        let protocolFd = PosixStdioTransport.isolateStdoutToStderr()
        XCTAssertGreaterThanOrEqual(protocolFd, 0)

        print("stray diagnostic log")
        Darwin.fflush(Darwin.stdout)

        let transport = PosixStdioTransport(
            inputFd: STDIN_FILENO,
            outputFd: protocolFd,
            closeOutputOnDeinit: false)
        let expectedFrame = #"{"jsonrpc":"2.0","id":1,"result":{}}"#
        XCTAssertTrue(transport.writeFrame(line: expectedFrame))

        // Restore stdout/stderr now so closing our duplicated descriptors releases pipe writers.
        Darwin.fflush(Darwin.stdout)
        _ = Darwin.dup2(savedStdout, STDOUT_FILENO)
        _ = Darwin.dup2(savedStderr, STDERR_FILENO)
        Darwin.close(protocolFd)

        let protocolData = try protocolPipe.fileHandleForReading.readToEnd() ?? Data()
        let stderrData = try stderrPipe.fileHandleForReading.readToEnd() ?? Data()

        let protocolText = try XCTUnwrap(String(data: protocolData, encoding: .utf8))
        let stderrText = try XCTUnwrap(String(data: stderrData, encoding: .utf8))

        XCTAssertEqual(protocolText, "\(expectedFrame)\n")
        XCTAssertTrue(stderrText.contains("stray diagnostic log"), "Expected stray print on stderr, got: \(stderrText)")
    }

    func testPosixStdioTransportReadsLinesAndHandlesEof() throws {
        let inputPipe = Pipe()
        let outputPipe = Pipe()

        let payload = "{\"id\":1}\r\n{\"id\":2}"
        try inputPipe.fileHandleForWriting.write(contentsOf: Data(payload.utf8))
        try inputPipe.fileHandleForWriting.close()

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor)

        let first = transport.readNextFrame()
        switch first.sealedType() {
        case .line(let line):
            XCTAssertEqual(line.value.text, #"{"id":1}"#)
        default:
            XCTFail("Expected Line frame, got \(first)")
        }

        let second = transport.readNextFrame()
        switch second.sealedType() {
        case .line(let line):
            XCTAssertEqual(line.value.text, #"{"id":2}"#)
        default:
            XCTFail("Expected Line frame, got \(second)")
        }

        let eof = transport.readNextFrame()
        switch eof.sealedType() {
        case .endOfStream:
            break
        default:
            XCTFail("Expected EndOfStream frame, got \(eof)")
        }
        try outputPipe.fileHandleForWriting.close()
    }

    func testPosixStdioTransportUnblocksReadOnCancel() {
        let inputPipe = Pipe()
        let outputPipe = Pipe()
        defer {
            try? inputPipe.fileHandleForWriting.close()
            try? outputPipe.fileHandleForWriting.close()
        }

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor)

        let unblockedExpectation = expectation(description: "readNextFrame unblocks on cancel")
        let resultBox = LockedBoolBox()
        DispatchQueue.global(qos: .userInitiated).async {
            let frame = transport.readNextFrame()
            if case .endOfStream = frame.sealedType() {
                resultBox.set(true)
            }
            unblockedExpectation.fulfill()
        }

        DispatchQueue.global(qos: .utility).asyncAfter(deadline: .now() + 0.05) {
            transport.cancel()
        }

        wait(for: [unblockedExpectation], timeout: 5.0)
        XCTAssertTrue(resultBox.get())
    }

    func testPosixStdioTransportRejectsOversizedLine() throws {
        let inputPipe = Pipe()
        let outputPipe = Pipe()
        defer { try? outputPipe.fileHandleForWriting.close() }

        let oversized = String(repeating: "a", count: 128) + "\n" + #"{"id":9}"# + "\n"
        try inputPipe.fileHandleForWriting.write(contentsOf: Data(oversized.utf8))
        try inputPipe.fileHandleForWriting.close()

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor,
            maxLineBytes: 32)

        let first = transport.readNextFrame()
        switch first.sealedType() {
        case .oversizedLine(let oversizedFrame):
            XCTAssertEqual(oversizedFrame.value.maxBytes, 32)
        default:
            XCTFail("Expected OversizedLine frame, got \(first)")
        }

        let second = transport.readNextFrame()
        switch second.sealedType() {
        case .line(let line):
            XCTAssertEqual(line.value.text, #"{"id":9}"#)
        default:
            XCTFail("Expected trailing valid Line frame, got \(second)")
        }
    }

    func testMcpHeadlessRunnerInvalidUtf8YieldsParseError() throws {
        let inputPipe = Pipe()
        let outputPipe = Pipe()

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor)

        let exitCodeExpectation = expectation(description: "MCP runner exits after invalid UTF-8")
        let exitCodeBox = LockedInt32Box()
        DispatchQueue.global(qos: .userInitiated).async {
            exitCodeBox.set(McpHeadlessRunner.run(transport: transport))
            exitCodeExpectation.fulfill()
        }

        var invalidLine = Data([0xFF, 0xFE, 0xFD])
        invalidLine.append(0x0A)
        try inputPipe.fileHandleForWriting.write(contentsOf: invalidLine)
        try inputPipe.fileHandleForWriting.close()

        let errorLine = try readLine(from: outputPipe.fileHandleForReading)
        wait(for: [exitCodeExpectation], timeout: 10.0)
        try outputPipe.fileHandleForWriting.close()

        XCTAssertEqual(exitCodeBox.get(), 0)
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(errorLine.utf8)) as? [String: Any])
        let errorObj = try XCTUnwrap(json["error"] as? [String: Any])
        XCTAssertEqual(errorObj["code"] as? Int, -32700)
    }

    func testMcpHeadlessRunnerPropagatesReadFailureExitCode() {
        let outputPipe = Pipe()
        defer { try? outputPipe.fileHandleForWriting.close() }

        let transport = PosixStdioTransport(
            inputFd: -1,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor)

        let exitCode = McpHeadlessRunner.run(transport: transport)
        XCTAssertNotEqual(exitCode, 0)
    }

    func testMcpHeadlessRunnerPropagatesWriteFailureExitCode() throws {
        let inputPipe = Pipe()
        let closedOutputPipe = Pipe()
        try closedOutputPipe.fileHandleForReading.close()
        let closedWriteFd = closedOutputPipe.fileHandleForWriting.fileDescriptor

        let initRequest =
            #"{"jsonrpc":"2.0","id":1,"method":"initialize","# +
            #""params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"test","version":"1.0"}}}"# +
            "\n"
        try inputPipe.fileHandleForWriting.write(contentsOf: Data(initRequest.utf8))
        try inputPipe.fileHandleForWriting.close()

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: closedWriteFd)

        let exitCode = McpHeadlessRunner.run(transport: transport)
        try? closedOutputPipe.fileHandleForWriting.close()
        XCTAssertNotEqual(exitCode, 0)
    }

    func testMcpHeadlessRunnerHandshakeInitializeAndToolsList() throws {
        let inputPipe = Pipe()
        let outputPipe = Pipe()

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor)

        let exitCodeExpectation = expectation(description: "MCP headless runner exits cleanly")
        let exitCodeBox = LockedInt32Box()
        DispatchQueue.global(qos: .userInitiated).async {
            exitCodeBox.set(McpHeadlessRunner.run(transport: transport))
            exitCodeExpectation.fulfill()
        }

        let initRequest =
            #"{"jsonrpc":"2.0","id":1,"method":"initialize","# +
            #""params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"test","version":"1.0"}}}"# +
            "\n"
        try inputPipe.fileHandleForWriting.write(contentsOf: Data(initRequest.utf8))

        let initLine = try readLine(from: outputPipe.fileHandleForReading)
        let initJson = try XCTUnwrap(
            JSONSerialization.jsonObject(with: Data(initLine.utf8)) as? [String: Any])
        XCTAssertEqual(initJson["id"] as? Int, 1)
        let initResult = try XCTUnwrap(initJson["result"] as? [String: Any])
        XCTAssertNotNil(initResult["protocolVersion"])
        XCTAssertNotNil(initResult["serverInfo"])

        let followUpRequests = [
            #"{"jsonrpc":"2.0","method":"notifications/initialized"}"#,
            #"{"jsonrpc":"2.0","id":2,"method":"tools/list"}"#,
        ].joined(separator: "\n") + "\n"
        try inputPipe.fileHandleForWriting.write(contentsOf: Data(followUpRequests.utf8))
        try inputPipe.fileHandleForWriting.close()

        let toolsLine = try readLine(from: outputPipe.fileHandleForReading)
        wait(for: [exitCodeExpectation], timeout: 10.0)
        try outputPipe.fileHandleForWriting.close()

        XCTAssertEqual(exitCodeBox.get(), 0)

        let toolsJson = try XCTUnwrap(
            JSONSerialization.jsonObject(with: Data(toolsLine.utf8)) as? [String: Any])
        XCTAssertEqual(toolsJson["id"] as? Int, 2)
        let toolsResult = try XCTUnwrap(toolsJson["result"] as? [String: Any])
        let tools = try XCTUnwrap(toolsResult["tools"] as? [[String: Any]])
        XCTAssertEqual(tools.count, 17)
        let toolNames = Set(tools.compactMap { $0["name"] as? String })
        XCTAssertTrue(toolNames.contains("list_favorites"))
    }

    private func readLine(from handle: FileHandle) throws -> String {
        var bytes = Data()
        while true {
            let chunk = try handle.read(upToCount: 1)
            guard let chunk, !chunk.isEmpty else { break }
            if chunk[0] == 0x0A { break }
            bytes.append(chunk)
        }
        return try XCTUnwrap(String(data: bytes, encoding: .utf8))
    }
}

private final class LockedBoolBox: @unchecked Sendable {
    private let lock = NSLock()
    private var value = false

    func set(_ newValue: Bool) {
        lock.lock()
        value = newValue
        lock.unlock()
    }

    func get() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return value
    }
}

private final class LockedInt32Box: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Int32 = -1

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
