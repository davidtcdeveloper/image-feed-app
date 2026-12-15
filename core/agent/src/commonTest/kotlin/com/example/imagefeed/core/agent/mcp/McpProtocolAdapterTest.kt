package com.example.imagefeed.core.agent.mcp

import com.example.imagefeed.core.agent.backpressure.BackpressureController
import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import com.example.imagefeed.core.agent.contract.AgentResourceDefinition
import com.example.imagefeed.core.agent.contract.AgentResourceHandler
import com.example.imagefeed.core.agent.contract.AgentResourceTemplate
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.AgentToolDefinition
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class InMemoryFrameTransport : FrameTransport {
    val inbound = Channel<String>(capacity = Channel.UNLIMITED)
    val outbound = Channel<String>(capacity = Channel.UNLIMITED)

    override fun receiveFrames(): Flow<String> = inbound.consumeAsFlow()

    override suspend fun sendFrame(line: String) {
        outbound.send(line)
    }

    suspend fun sendInbound(line: String) {
        inbound.send(line)
    }

    suspend fun receiveOutboundJson(): JsonObject = Json.parseToJsonElement(outbound.receive()).jsonObject
}

class McpProtocolAdapterTest {
    private fun createAdapter(
        transport: InMemoryFrameTransport,
        registry: DefaultAgentCapabilityRegistry = DefaultAgentCapabilityRegistry(),
    ): McpProtocolAdapter =
        McpProtocolAdapter(
            transport = transport,
            registry = registry,
            backpressureController = BackpressureController(),
        )

    @Test
    fun `pre-initialization gating allows ping and rejects operational methods`() =
        runTest {
            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport)
            val serverJob = launch { adapter.run() }

            // ping before initialize is allowed
            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"ping"}""")
            val pingResp = transport.receiveOutboundJson()
            assertEquals(1, pingResp["id"]!!.jsonPrimitive.int)
            assertTrue(pingResp.containsKey("result"))

            // tools/list before initialize is rejected
            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
            val gatedResp = transport.receiveOutboundJson()
            assertEquals(2, gatedResp["id"]!!.jsonPrimitive.int)
            assertEquals(JsonRpcErrorCode.INVALID_REQUEST, gatedResp["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.inbound.close()
            serverJob.join()
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `initialize negotiates 2025-06-18 and 2025-03-26 protocol versions`() =
        runTest {
            val transport1 = InMemoryFrameTransport()
            val adapter1 = createAdapter(transport1)
            val job1 = launch { adapter1.run() }

            transport1.sendInbound(
                """{"jsonrpc":"2.0","id":"init-1","method":"initialize","params":{"protocolVersion":"2025-06-18"}}""",
            )
            val resp1 = transport1.receiveOutboundJson()
            val result1 = resp1["result"]!!.jsonObject
            assertEquals("2025-06-18", result1["protocolVersion"]!!.jsonPrimitive.content)
            assertEquals("imagefeed-mcp", result1["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)

            // notifications/initialized produces no response
            transport1.sendInbound("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
            transport1.inbound.close()
            job1.join()
            assertTrue(transport1.outbound.isEmpty)

            val transport2 = InMemoryFrameTransport()
            val adapter2 = createAdapter(transport2)
            val job2 = launch { adapter2.run() }
            transport2.sendInbound(
                """{"jsonrpc":"2.0","id":10,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}""",
            )
            val resp2 = transport2.receiveOutboundJson()
            assertEquals("2025-03-26", resp2["result"]!!.jsonObject["protocolVersion"]!!.jsonPrimitive.content)
            transport2.inbound.close()
            job2.join()
        }

    @Test
    fun `json-rpc error codes for parse error invalid request method not found and invalid params`() =
        runTest {
            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{not valid json""")
            val parseErr = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.PARSE_ERROR, parseErr["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.sendInbound("""{"jsonrpc":"1.0","id":1,"method":"ping"}""")
            val invalidReq = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.INVALID_REQUEST, invalidReq["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":3,"method":"unknown/method"}""")
            val methodNotFound = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.METHOD_NOT_FOUND, methodNotFound["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.sendInbound("""{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"missing_tool"}}""")
            val invalidParams = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.INVALID_PARAMS, invalidParams["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `tools list tools call success and domain error and resources read`() =
        runTest {
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "echo_photo",
                    description = "Echoes photo",
                    inputSchema = buildJsonObject { put("type", "object") },
                    pool = BackpressurePool.METADATA,
                ),
            ) { args ->
                val fail = args["fail"]?.jsonPrimitive?.content == "true"
                if (fail) {
                    AgentResponse.ToolFailure("Photo not found")
                } else {
                    AgentResponse.ToolSuccess(
                        listOf(
                            AgentContent.StructuredText("""{"id":"p1"}"""),
                            AgentContent.ResourceLink(
                                uri = "imagefeed://photo/p1/image",
                                name = "Photo p1",
                            ),
                        ),
                    )
                }
            }

            registry.registerResource(
                AgentResourceDefinition(
                    uri = "imagefeed://favorites",
                    name = "Favorites",
                    description = "Saved photos",
                    mimeType = "application/json",
                ),
                object : AgentResourceHandler {
                    override val pool: BackpressurePool = BackpressurePool.LOCAL_FAVORITES

                    override suspend fun read(uri: String): AgentResponse =
                        AgentResponse.ResourceSuccess(
                            listOf(AgentResourceContent.TextResource(uri, "application/json", "[]")),
                        )
                },
            )

            registry.registerResourceTemplate(
                AgentResourceTemplate(
                    uriTemplate = "imagefeed://photo/{id}/image",
                    name = "Photo Image",
                    description = "JPEG image",
                    mimeType = "image/jpeg",
                ),
                object : AgentResourceHandler {
                    override val pool: BackpressurePool = BackpressurePool.IMAGE_FETCH

                    override suspend fun read(uri: String): AgentResponse =
                        AgentResponse.ResourceSuccess(
                            listOf(AgentResourceContent.BlobResource(uri, "image/jpeg", "AQID")),
                        )
                },
            )

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
            val toolsResp = transport.receiveOutboundJson()["result"]!!.jsonObject["tools"]!!.jsonArray
            assertEquals(1, toolsResp.size)
            assertEquals("echo_photo", toolsResp[0].jsonObject["name"]!!.jsonPrimitive.content)
            assertTrue(
                toolsResp[0]
                    .jsonObject["annotations"]!!
                    .jsonObject["readOnlyHint"]!!
                    .jsonPrimitive.boolean,
            )

            transport.sendInbound("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"echo_photo","arguments":{}}}""")
            val callOk = transport.receiveOutboundJson()["result"]!!.jsonObject
            assertFalse(callOk["isError"]!!.jsonPrimitive.boolean)
            assertEquals(2, callOk["content"]!!.jsonArray.size)

            transport.sendInbound(
                """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"echo_photo","arguments":{"fail":"true"}}}""",
            )
            val callErr = transport.receiveOutboundJson()["result"]!!.jsonObject
            assertTrue(callErr["isError"]!!.jsonPrimitive.boolean)
            assertEquals(
                "Photo not found",
                callErr["content"]!!
                    .jsonArray[0]
                    .jsonObject["text"]!!
                    .jsonPrimitive.content,
            )

            transport.sendInbound("""{"jsonrpc":"2.0","id":5,"method":"resources/read","params":{"uri":"imagefeed://favorites"}}""")
            val favRes = transport.receiveOutboundJson()["result"]!!.jsonObject["contents"]!!.jsonArray
            assertEquals("[]", favRes[0].jsonObject["text"]!!.jsonPrimitive.content)

            transport.sendInbound("""{"jsonrpc":"2.0","id":6,"method":"resources/read","params":{"uri":"imagefeed://photo/abc/image"}}""")
            val imgRes = transport.receiveOutboundJson()["result"]!!.jsonObject["contents"]!!.jsonArray
            assertEquals("AQID", imgRes[0].jsonObject["blob"]!!.jsonPrimitive.content)

            transport.sendInbound("""{"jsonrpc":"2.0","id":7,"method":"logging/setLevel","params":{"level":"warning"}}""")
            val logNotification = transport.receiveOutboundJson()
            assertEquals("notifications/message", logNotification["method"]!!.jsonPrimitive.content)
            assertEquals("warning", logNotification["params"]!!.jsonObject["level"]!!.jsonPrimitive.content)
            val setLevelResp = transport.receiveOutboundJson()
            assertEquals(7, setLevelResp["id"]!!.jsonPrimitive.int)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `notifications cancelled aborts active tool call job`() =
        runTest {
            val started = CompletableDeferred<Unit>()
            val neverCompletes = CompletableDeferred<Unit>()
            val cancelledFlag = CompletableDeferred<Unit>()

            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "slow_tool",
                    description = "Slow",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                try {
                    started.complete(Unit)
                    neverCompletes.await()
                    AgentResponse.ToolSuccess(emptyList())
                } finally {
                    cancelledFlag.complete(Unit)
                }
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":"req-99","method":"tools/call","params":{"name":"slow_tool"}}""")
            started.await()

            transport.sendInbound("""{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":"req-99"}}""")
            cancelledFlag.await()

            // Verify server still responsive after cancellation
            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"ping"}""")
            val pingResp = transport.receiveOutboundJson()
            assertEquals(2, pingResp["id"]!!.jsonPrimitive.int)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `eof on inbound drains in-flight requests before closing outbound`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "delayed_tool",
                    description = "Delayed",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                started.complete(Unit)
                gate.await()
                AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("done")))
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"delayed_tool"}}""")
            started.await()

            // Close inbound immediately while request id=2 is still suspended on gate
            transport.inbound.close()
            gate.complete(Unit)
            serverJob.join()

            val resp = transport.receiveOutboundJson()
            assertEquals(2, resp["id"]!!.jsonPrimitive.int)
            assertFalse(resp["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)
        }

    @Test
    fun `uncaught handler exception returns internal error without crashing server`() =
        runTest {
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "throwing_tool",
                    description = "Throws",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                error("Unexpected failure")
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"throwing_tool"}}""")
            val errResp = transport.receiveOutboundJson()
            assertEquals(2, errResp["id"]!!.jsonPrimitive.int)
            assertEquals(JsonRpcErrorCode.INTERNAL_ERROR, errResp["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            // Server remains alive for subsequent requests
            transport.sendInbound("""{"jsonrpc":"2.0","id":3,"method":"ping"}""")
            val pingResp = transport.receiveOutboundJson()
            assertEquals(3, pingResp["id"]!!.jsonPrimitive.int)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `resources list templates list not found and invalid params error codes`() =
        runTest {
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "echo",
                    description = "Echo",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                AgentResponse.ToolSuccess(emptyList())
            }
            registry.registerResource(
                AgentResourceDefinition(
                    uri = "imagefeed://favorites",
                    name = "Favorites",
                    description = "Saved",
                    mimeType = "application/json",
                ),
                object : AgentResourceHandler {
                    override val pool: BackpressurePool = BackpressurePool.LOCAL_FAVORITES

                    override suspend fun read(uri: String): AgentResponse = AgentResponse.ResourceNotFound(uri, "Missing resource")
                },
            )
            registry.registerResourceTemplate(
                AgentResourceTemplate(
                    uriTemplate = "imagefeed://photo/{id}",
                    name = "Photo",
                    description = "Photo",
                    mimeType = "application/json",
                ),
                object : AgentResourceHandler {
                    override val pool: BackpressurePool = BackpressurePool.METADATA

                    override suspend fun read(uri: String): AgentResponse = AgentResponse.ResourceNotFound(uri, "Missing photo")
                },
            )

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"resources/list"}""")
            val listResp = transport.receiveOutboundJson()["result"]!!.jsonObject["resources"]!!.jsonArray
            assertEquals(1, listResp.size)
            assertEquals("imagefeed://favorites", listResp[0].jsonObject["uri"]!!.jsonPrimitive.content)

            transport.sendInbound("""{"jsonrpc":"2.0","id":3,"method":"resources/templates/list"}""")
            val tmplResp = transport.receiveOutboundJson()["result"]!!.jsonObject["resourceTemplates"]!!.jsonArray
            assertEquals(1, tmplResp.size)
            assertEquals("imagefeed://photo/{id}", tmplResp[0].jsonObject["uriTemplate"]!!.jsonPrimitive.content)

            transport.sendInbound("""{"jsonrpc":"2.0","id":4,"method":"resources/read","params":{"uri":"imagefeed://unknown"}}""")
            val unknownRes = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.RESOURCE_NOT_FOUND, unknownRes["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.sendInbound("""{"jsonrpc":"2.0","id":5,"method":"resources/read","params":{"uri":"imagefeed://favorites"}}""")
            val notFoundRes = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.RESOURCE_NOT_FOUND, notFoundRes["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.sendInbound("""{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"echo","arguments":"bad"}}""")
            val badArgs = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.INVALID_PARAMS, badArgs["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.sendInbound("""{"jsonrpc":"2.0","id":7,"method":"logging/setLevel","params":{"level":"invalid"}}""")
            val badLevel = transport.receiveOutboundJson()
            assertEquals(JsonRpcErrorCode.INVALID_PARAMS, badLevel["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `notifications cancelled frees saturated backpressure semaphore permit for waiting call`() =
        runTest {
            val started = List(3) { CompletableDeferred<Unit>() }
            val gates = List(3) { CompletableDeferred<Unit>() }
            val fourthCompleted = CompletableDeferred<Unit>()

            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "pool_tool",
                    description = "Pool test",
                    inputSchema = buildJsonObject { put("type", "object") },
                    pool = BackpressurePool.METADATA,
                ),
            ) { args ->
                val slot = args["slot"]!!.jsonPrimitive.int
                if (slot < 3) {
                    started[slot].complete(Unit)
                    gates[slot].await()
                } else {
                    fourthCompleted.complete(Unit)
                }
                AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("slot-$slot")))
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":0,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            repeat(3) { idx ->
                transport.sendInbound(
                    """{"jsonrpc":"2.0","id":"req-$idx","method":"tools/call","params":{"name":"pool_tool","arguments":{"slot":$idx}}}""",
                )
            }
            started.forEach { it.await() }

            // 4th call waits on saturated METADATA pool (3 permits)
            transport.sendInbound(
                """{"jsonrpc":"2.0","id":"req-3","method":"tools/call","params":{"name":"pool_tool","arguments":{"slot":3}}}""",
            )
            assertFalse(fourthCompleted.isCompleted)

            // Cancel req-0 -> frees its Semaphore permit so req-3 runs without unblocking req-1 or req-2
            transport.sendInbound("""{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":"req-0"}}""")
            fourthCompleted.await()

            val resp = transport.receiveOutboundJson()
            assertEquals("req-3", resp["id"]!!.jsonPrimitive.content)
            assertFalse(resp["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)

            gates[1].complete(Unit)
            gates[2].complete(Unit)
            transport.receiveOutboundJson()
            transport.receiveOutboundJson()

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `unpaced pipelined initialize burst initializes before subsequent requests`() =
        runTest {
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "list_favorites",
                    description = "List favorites",
                    inputSchema = buildJsonObject { put("type", "object") },
                    pool = BackpressurePool.METADATA,
                ),
            ) {
                AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("[]")))
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            // Send initialize + notifications/initialized + tools/list + tools/call without awaiting initialize response
            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""")
            transport.sendInbound("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
            transport.sendInbound("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"list_favorites","arguments":{}}}""")
            transport.inbound.close()

            val responses =
                listOf(
                    transport.receiveOutboundJson(),
                    transport.receiveOutboundJson(),
                    transport.receiveOutboundJson(),
                ).associateBy { it["id"]!!.jsonPrimitive.int }

            assertTrue(responses[1]!!.containsKey("result"))
            assertTrue(responses[2]!!.containsKey("result"))
            assertFalse(responses[3]!!["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)
            serverJob.join()
        }

    @Test
    fun `2025-03-26 omits resource_link blocks while 2025-06-18 includes them`() =
        runTest {
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "photo_tool",
                    description = "Photo",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                AgentResponse.ToolSuccess(
                    listOf(
                        AgentContent.StructuredText("""{"id":"p1"}"""),
                        AgentContent.ResourceLink(uri = "imagefeed://photo/p1", name = "p1"),
                    ),
                )
            }

            // Negotiate 2025-03-26 -> resource_link omitted
            val tOld = InMemoryFrameTransport()
            val aOld = createAdapter(tOld, registry)
            val jOld = launch { aOld.run() }
            tOld.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}""")
            tOld.receiveOutboundJson()
            tOld.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"photo_tool","arguments":{}}}""")
            val oldContent = tOld.receiveOutboundJson()["result"]!!.jsonObject["content"]!!.jsonArray
            assertEquals(1, oldContent.size)
            assertEquals("text", oldContent[0].jsonObject["type"]!!.jsonPrimitive.content)
            tOld.inbound.close()
            jOld.join()

            // Negotiate 2025-06-18 -> resource_link included
            val tNew = InMemoryFrameTransport()
            val aNew = createAdapter(tNew, registry)
            val jNew = launch { aNew.run() }
            tNew.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""")
            tNew.receiveOutboundJson()
            tNew.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"photo_tool","arguments":{}}}""")
            val newContent = tNew.receiveOutboundJson()["result"]!!.jsonObject["content"]!!.jsonArray
            assertEquals(2, newContent.size)
            assertEquals("resource_link", newContent[1].jsonObject["type"]!!.jsonPrimitive.content)
            tNew.inbound.close()
            jNew.join()
        }

    @Test
    fun `ToolFailure errorCode is preserved in CallToolResult`() =
        runTest {
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "failing_tool",
                    description = "Fails",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                AgentResponse.ToolFailure(message = "Bad input", errorCode = "INVALID_PARAMS")
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"failing_tool"}}""")
            val result = transport.receiveOutboundJson()["result"]!!.jsonObject
            assertTrue(result["isError"]!!.jsonPrimitive.boolean)
            assertEquals("INVALID_PARAMS", result["errorCode"]!!.jsonPrimitive.content)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `duplicate concurrent request id is rejected with INVALID_REQUEST without cancelling original`() =
        runTest {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "slow_echo",
                    description = "Slow",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) {
                started.complete(Unit)
                gate.await()
                AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("original-done")))
            }

            val transport = InMemoryFrameTransport()
            val adapter = createAdapter(transport, registry)
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":"dup-1","method":"tools/call","params":{"name":"slow_echo"}}""")
            started.await()

            transport.sendInbound("""{"jsonrpc":"2.0","id":"dup-1","method":"ping"}""")
            val dupErr = transport.receiveOutboundJson()
            assertEquals("dup-1", dupErr["id"]!!.jsonPrimitive.content)
            assertEquals(JsonRpcErrorCode.INVALID_REQUEST, dupErr["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

            gate.complete(Unit)
            val origResp = transport.receiveOutboundJson()
            assertEquals("dup-1", origResp["id"]!!.jsonPrimitive.content)
            assertFalse(origResp["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)

            transport.inbound.close()
            serverJob.join()
        }

    @Test
    fun `inbound admission bound applies backpressure when maxInFlightRequests is saturated`() =
        runTest {
            val started = List(2) { CompletableDeferred<Unit>() }
            val gates = List(2) { CompletableDeferred<Unit>() }
            val thirdEntered = CompletableDeferred<Unit>()

            val registry = DefaultAgentCapabilityRegistry()
            registry.registerTool(
                AgentToolDefinition(
                    name = "gated_tool",
                    description = "Gated",
                    inputSchema = buildJsonObject { put("type", "object") },
                ),
            ) { args ->
                val idx = args["idx"]!!.jsonPrimitive.int
                if (idx < 2) {
                    started[idx].complete(Unit)
                    gates[idx].await()
                } else {
                    thirdEntered.complete(Unit)
                }
                AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("ok-$idx")))
            }

            val transport = InMemoryFrameTransport()
            val adapter =
                McpProtocolAdapter(
                    transport = transport,
                    registry = registry,
                    backpressureController = BackpressureController(),
                    maxInFlightRequests = 2,
                )
            val serverJob = launch { adapter.run() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":0,"method":"initialize","params":{}}""")
            transport.receiveOutboundJson()

            transport.sendInbound("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"gated_tool","arguments":{"idx":0}}}""")
            transport.sendInbound("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"gated_tool","arguments":{"idx":1}}}""")
            started.forEach { it.await() }

            transport.sendInbound("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"gated_tool","arguments":{"idx":2}}}""")
            testScheduler.runCurrent()
            assertFalse(thirdEntered.isCompleted)

            gates[0].complete(Unit)
            thirdEntered.await()
            gates[1].complete(Unit)

            repeat(3) { transport.receiveOutboundJson() }
            transport.inbound.close()
            serverJob.join()
        }
}
