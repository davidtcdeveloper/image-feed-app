package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.mcp.FrameTransport
import com.example.imagefeed.core.agent.mcp.McpProtocolAdapter
import dev.zacsweers.metro.createGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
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

    data object EndOfStream : McpInboundFrame
}

abstract class McpTransportBridge {
    abstract fun readNextFrame(): McpInboundFrame

    abstract fun writeFrame(line: String)
}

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

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
private class BridgeFrameTransport(
    private val bridge: McpTransportBridge,
) : FrameTransport {
    override fun receiveFrames(): Flow<String> =
        flow {
            var active = true
            while (active && currentCoroutineContext().isActive) {
                when (val frame = bridge.readNextFrame()) {
                    is McpInboundFrame.EndOfStream -> active = false
                    is McpInboundFrame.Line -> {
                        if (frame.text.isNotBlank()) {
                            emit(frame.text)
                        }
                    }
                }
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun sendFrame(line: String) {
        withContext(Dispatchers.IO) {
            bridge.writeFrame(line)
        }
    }
}
