package com.example.imagefeed.core.agent.contract

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

sealed interface ValidationResult<out T> {
    data class Valid<out T>(
        val value: T,
    ) : ValidationResult<T>

    data class Invalid(
        val reason: String,
    ) : ValidationResult<Nothing>
}

object AgentInputValidator {
    private val idRegex = Regex("^[A-Za-z0-9_-]{1,64}$")

    const val DEFAULT_PAGE: Int = 1
    const val MIN_PAGE: Int = 1

    const val DEFAULT_PER_PAGE: Int = 10
    const val MIN_PER_PAGE: Int = 1
    const val MAX_PER_PAGE: Int = 20

    const val DEFAULT_COUNT: Int = 1
    const val MIN_COUNT: Int = 1
    const val MAX_COUNT: Int = 10

    const val DEFAULT_MAX_IMAGES: Int = 0
    const val MIN_MAX_IMAGES: Int = 0
    const val MAX_MAX_IMAGES: Int = 3

    const val DEFAULT_IMAGE_WIDTH_PX: Int = 512
    const val MIN_IMAGE_WIDTH_PX: Int = 64
    const val MAX_IMAGE_WIDTH_PX: Int = 1024

    const val DEFAULT_QUALITY: Int = 75
    const val MIN_QUALITY: Int = 10
    const val MAX_QUALITY: Int = 85

    const val DEFAULT_LIMIT: Int = 20
    const val MIN_LIMIT: Int = 1
    const val MAX_LIMIT: Int = 50

    const val DEFAULT_OFFSET: Int = 0
    const val MIN_OFFSET: Int = 0

    fun validateId(
        raw: String,
        fieldName: String = "id",
    ): ValidationResult<String> {
        val trimmed = raw.trim()
        return if (idRegex.matches(trimmed)) {
            ValidationResult.Valid(trimmed)
        } else {
            ValidationResult.Invalid(
                "Invalid $fieldName: must match ^[A-Za-z0-9_-]{1,64}$",
            )
        }
    }

    fun requireNonBlankString(
        arguments: JsonObject,
        key: String,
    ): ValidationResult<String> {
        val element = arguments[key]
        val primitive = element as? JsonPrimitive
        val value = if (primitive != null && primitive.isString) primitive.content.trim() else ""
        return if (value.isNotEmpty()) {
            ValidationResult.Valid(value)
        } else {
            ValidationResult.Invalid("Missing or blank required parameter '$key'.")
        }
    }

    fun requireValidId(
        arguments: JsonObject,
        key: String,
    ): ValidationResult<String> =
        when (val extracted = requireNonBlankString(arguments, key)) {
            is ValidationResult.Invalid -> extracted
            is ValidationResult.Valid -> validateId(extracted.value, fieldName = key)
        }

    fun clampPage(value: Int): Int = value.coerceAtLeast(MIN_PAGE)

    fun clampPerPage(value: Int): Int = value.coerceIn(MIN_PER_PAGE, MAX_PER_PAGE)

    fun clampCount(value: Int): Int = value.coerceIn(MIN_COUNT, MAX_COUNT)

    fun clampMaxImages(value: Int): Int = value.coerceIn(MIN_MAX_IMAGES, MAX_MAX_IMAGES)

    fun clampImageWidthPx(value: Int): Int = value.coerceIn(MIN_IMAGE_WIDTH_PX, MAX_IMAGE_WIDTH_PX)

    fun clampQuality(value: Int): Int = value.coerceIn(MIN_QUALITY, MAX_QUALITY)

    fun clampLimit(value: Int): Int = value.coerceIn(MIN_LIMIT, MAX_LIMIT)

    fun clampOffset(value: Int): Int = value.coerceAtLeast(MIN_OFFSET)
}

fun AgentInputValidator.optionalString(
    arguments: JsonObject,
    key: String,
    default: String = "",
): String {
    val primitive = arguments[key] as? JsonPrimitive
    return if (primitive != null && primitive.isString) {
        primitive.content.trim()
    } else {
        default
    }
}

fun AgentInputValidator.optionalBoolean(
    arguments: JsonObject,
    key: String,
    default: Boolean = false,
): Boolean {
    val primitive = arguments[key] as? JsonPrimitive
    return primitive?.booleanOrNull ?: default
}

fun AgentInputValidator.optionalInt(
    arguments: JsonObject,
    key: String,
    default: Int,
): Int {
    val primitive = arguments[key] as? JsonPrimitive
    return primitive?.intOrNull ?: default
}

fun AgentInputValidator.extractPage(arguments: JsonObject): Int =
    clampPage(optionalInt(arguments, "page", AgentInputValidator.DEFAULT_PAGE))

fun AgentInputValidator.extractPerPage(arguments: JsonObject): Int =
    clampPerPage(optionalInt(arguments, "per_page", AgentInputValidator.DEFAULT_PER_PAGE))

fun AgentInputValidator.extractCount(arguments: JsonObject): Int =
    clampCount(optionalInt(arguments, "count", AgentInputValidator.DEFAULT_COUNT))

fun AgentInputValidator.extractMaxImages(arguments: JsonObject): Int =
    clampMaxImages(optionalInt(arguments, "max_images", AgentInputValidator.DEFAULT_MAX_IMAGES))

fun AgentInputValidator.extractImageWidthPx(
    arguments: JsonObject,
    key: String = "image_width_px",
): Int =
    clampImageWidthPx(
        optionalInt(arguments, key, AgentInputValidator.DEFAULT_IMAGE_WIDTH_PX),
    )

fun AgentInputValidator.extractQuality(arguments: JsonObject): Int =
    clampQuality(optionalInt(arguments, "quality", AgentInputValidator.DEFAULT_QUALITY))

fun AgentInputValidator.extractLimit(arguments: JsonObject): Int =
    clampLimit(optionalInt(arguments, "limit", AgentInputValidator.DEFAULT_LIMIT))

fun AgentInputValidator.extractOffset(arguments: JsonObject): Int =
    clampOffset(optionalInt(arguments, "offset", AgentInputValidator.DEFAULT_OFFSET))
