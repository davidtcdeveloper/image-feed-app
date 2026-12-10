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
        transport.writeFrame(line: expectedFrame)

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

        let first = transport.readNextFrame() as? McpInboundFrame.Line
        XCTAssertEqual(first?.text, #"{"id":1}"#)

        let second = transport.readNextFrame() as? McpInboundFrame.Line
        XCTAssertEqual(second?.text, #"{"id":2}"#)

        XCTAssertTrue(transport.readNextFrame() is McpInboundFrame.EndOfStream)
        try outputPipe.fileHandleForWriting.close()
    }

    func testMcpHeadlessRunnerHandshakeInitializeAndToolsList() throws {
        let inputPipe = Pipe()
        let outputPipe = Pipe()

        let transport = PosixStdioTransport(
            inputFd: inputPipe.fileHandleForReading.fileDescriptor,
            outputFd: outputPipe.fileHandleForWriting.fileDescriptor)

        let exitCodeExpectation = expectation(description: "MCP headless runner exits cleanly")
        var runnerExitCode: Int32 = -1
        DispatchQueue.global(qos: .userInitiated).async {
            runnerExitCode = McpHeadlessRunner.run(transport: transport)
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

        wait(for: [exitCodeExpectation], timeout: 10.0)
        try outputPipe.fileHandleForWriting.close()

        XCTAssertEqual(runnerExitCode, 0)

        let toolsLine = try readLine(from: outputPipe.fileHandleForReading)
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
