package com.example.imagefeed.core.agent.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object JsonRpcErrorCode {
    const val PARSE_ERROR: Int = -32700
    const val INVALID_REQUEST: Int = -32600
    const val METHOD_NOT_FOUND: Int = -32601
    const val INVALID_PARAMS: Int = -32602
    const val INTERNAL_ERROR: Int = -32603
    const val RESOURCE_NOT_FOUND: Int = -32002
}

object McpProtocolVersion {
    const val V_2025_06_18: String = "2025-06-18"
    const val V_2025_03_26: String = "2025-03-26"
}

sealed interface McpLogLevelParseResult {
    data class Valid(
        val level: McpLogLevel,
    ) : McpLogLevelParseResult

    data object Invalid : McpLogLevelParseResult
}

enum class McpLogLevel(
    val wireName: String,
) {
    DEBUG("debug"),
    INFO("info"),
    NOTICE("notice"),
    WARNING("warning"),
    ERROR("error"),
    CRITICAL("critical"),
    ALERT("alert"),
    EMERGENCY("emergency"),
    ;

    companion object {
        internal fun fromWireName(raw: String): McpLogLevelParseResult =
            when (val matched = entries.firstOrNull { it.wireName == raw.lowercase() }) {
                null -> McpLogLevelParseResult.Invalid
                else -> McpLogLevelParseResult.Valid(matched)
            }
    }
}

data class McpServerInfo(
    val name: String = "imagefeed-mcp",
    val version: String = "1.0.0",
)

internal object JsonRpcWire {
    val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encodeResult(
        id: JsonElement,
        result: JsonObject,
    ): String {
        val envelope =
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put("result", result)
            }
        return json.encodeToString(JsonObject.serializer(), envelope)
    }

    fun encodeError(
        id: JsonElement,
        code: Int,
        message: String,
    ): String {
        val envelope =
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put(
                    "error",
                    buildJsonObject {
                        put("code", code)
                        put("message", message)
                    },
                )
            }
        return json.encodeToString(JsonObject.serializer(), envelope)
    }

    fun encodeNotification(
        method: String,
        params: JsonObject,
    ): String {
        val envelope =
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", method)
                put("params", params)
            }
        return json.encodeToString(JsonObject.serializer(), envelope)
    }

    fun requestIdKey(id: JsonPrimitive): String = if (id.isString) "s:${id.content}" else "n:${id.content}"
}
