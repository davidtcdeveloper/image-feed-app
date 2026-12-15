package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.mcp.FrameTransport
import com.example.imagefeed.core.agent.mcp.McpProtocolAdapter
import dev.zacsweers.metro.createGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

sealed interface McpInboundFrame {
    data class Line(
        val text: String,
    ) : McpInboundFrame

    data object InvalidEncoding : McpInboundFrame

    data class OversizedLine(
        val maxBytes: Int,
    ) : McpInboundFrame

    data class ReadError(
        val message: String,
    ) : McpInboundFrame

    data object EndOfStream : McpInboundFrame
}

abstract class McpTransportBridge {
    abstract fun readNextFrame(): McpInboundFrame

    abstract fun writeFrame(line: String): Boolean

    open fun cancel() {}
}

class McpTransportIoException(
    message: String,
) : RuntimeException(message)

/**
 * Thin Swift-facing entry point for running the headless MCP server over a platform transport.
 */
object McpServerBridge {
    private val graph: AgentGraph by lazy { createGraph<AgentGraph>() }

    suspend fun run(transport: McpTransportBridge): Int {
        val adapter =
            McpProtocolAdapter(
                transport = BridgeFrameTransport(transport),
                registry = graph.registry,
                backpressureController = graph.backpressureController,
            )
        adapter.run()
        return 0
    }
}

private class BridgeFrameTransport(
    private val bridge: McpTransportBridge,
) : FrameTransport {
    override fun receiveFrames(): Flow<String> =
        flow {
            val job = currentCoroutineContext()[Job]
            val completionHandle = job?.invokeOnCompletion { bridge.cancel() }
            try {
                var active = true
                while (active && currentCoroutineContext().isActive) {
                    when (val frame = bridge.readNextFrame()) {
                        is McpInboundFrame.EndOfStream -> active = false
                        is McpInboundFrame.InvalidEncoding -> emit("{")
                        is McpInboundFrame.OversizedLine -> emit("{")
                        is McpInboundFrame.ReadError -> throw McpTransportIoException(frame.message)
                        is McpInboundFrame.Line -> {
                            if (frame.text.isNotBlank()) {
                                emit(frame.text)
                            }
                        }
                    }
                }
            } finally {
                completionHandle?.dispose()
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun sendFrame(line: String) {
        withContext(Dispatchers.IO) {
            if (!bridge.writeFrame(line)) {
                throw McpTransportIoException("Failed to write MCP frame to transport")
            }
        }
    }
}
