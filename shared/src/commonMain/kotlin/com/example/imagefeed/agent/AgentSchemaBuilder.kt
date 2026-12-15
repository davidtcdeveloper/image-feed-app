package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentInputValidator
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun objectSchema(
    properties: JsonObject,
    required: List<String> = emptyList(),
): JsonObject =
    buildJsonObject {
        put("type", "object")
        put("properties", properties)
        if (required.isNotEmpty()) {
            put(
                "required",
                buildJsonArray {
                    required.forEach { add(JsonPrimitive(it)) }
                },
            )
        }
    }

internal fun stringSchema(description: String): JsonElement =
    buildJsonObject {
        put("type", "string")
        put("description", description)
    }

internal fun enumStringSchema(
    description: String,
    values: List<String>,
): JsonElement =
    buildJsonObject {
        put("type", "string")
        put("description", description)
        put(
            "enum",
            buildJsonArray {
                values.forEach { add(JsonPrimitive(it)) }
            },
        )
    }

internal fun minIntSchema(
    description: String,
    minimum: Int,
    default: Int,
): JsonElement =
    buildJsonObject {
        put("type", "integer")
        put("description", description)
        put("minimum", minimum)
        put("default", default)
    }

internal fun boundedIntSchema(
    description: String,
    minimum: Int,
    maximum: Int,
    default: Int,
): JsonElement =
    buildJsonObject {
        put("type", "integer")
        put("description", description)
        put("minimum", minimum)
        put("maximum", maximum)
        put("default", default)
    }

internal fun boolSchema(
    description: String,
    default: Boolean = false,
): JsonElement =
    buildJsonObject {
        put("type", "boolean")
        put("description", description)
        put("default", default)
    }

internal fun JsonObjectBuilder.putPaginationProperties() {
    put(
        "page",
        minIntSchema(
            description = "Page number (>= 1, default 1)",
            minimum = AgentInputValidator.MIN_PAGE,
            default = AgentInputValidator.DEFAULT_PAGE,
        ),
    )
    put(
        "per_page",
        boundedIntSchema(
            description = "Items per page (1..20, default 10)",
            minimum = AgentInputValidator.MIN_PER_PAGE,
            maximum = AgentInputValidator.MAX_PER_PAGE,
            default = AgentInputValidator.DEFAULT_PER_PAGE,
        ),
    )
}

internal fun JsonObjectBuilder.putInlineImageProperties() {
    put(
        "include_images",
        boolSchema(
            description = "Include up to max_images inline Base64 thumbnails",
            default = false,
        ),
    )
    put(
        "max_images",
        boundedIntSchema(
            description = "Max inline images (0..3, default 0; 1 when include_images is true)",
            minimum = AgentInputValidator.MIN_MAX_IMAGES,
            maximum = AgentInputValidator.MAX_MAX_IMAGES,
            default = AgentInputValidator.DEFAULT_MAX_IMAGES,
        ),
    )
    put(
        "image_width_px",
        boundedIntSchema(
            description = "Inline image width in px (64..1024, default 512)",
            minimum = AgentInputValidator.MIN_IMAGE_WIDTH_PX,
            maximum = AgentInputValidator.MAX_IMAGE_WIDTH_PX,
            default = AgentInputValidator.DEFAULT_IMAGE_WIDTH_PX,
        ),
    )
}
