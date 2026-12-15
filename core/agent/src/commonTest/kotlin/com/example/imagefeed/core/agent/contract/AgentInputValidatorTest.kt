package com.example.imagefeed.core.agent.contract

import com.example.imagefeed.model.AppError
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AgentInputValidatorTest {
    @Test
    fun `validateId accepts valid alphanumeric underscore and hyphen ids`() {
        val validIds = listOf("a", "photo_123", "col-XYZ_09", "a".repeat(64))
        validIds.forEach { id ->
            val result = AgentInputValidator.validateId(id, "photo_id")
            val valid = assertIs<ValidationResult.Valid<String>>(result)
            assertEquals(id, valid.value)
        }
    }

    @Test
    fun `validateId rejects blank path traversal special chars and overlong ids`() {
        val invalidIds =
            listOf(
                "",
                "   ",
                "../secret",
                "a/b",
                "photo?client_id=1",
                "photo#fragment",
                "hello world",
                "a".repeat(65),
            )
        invalidIds.forEach { id ->
            val result = AgentInputValidator.validateId(id, "photo_id")
            assertIs<ValidationResult.Invalid>(result, "Expected invalid for '$id'")
        }
    }

    @Test
    fun `numeric clamping enforces bounds and defaults`() {
        val empty = buildJsonObject {}
        assertEquals(1, AgentInputValidator.extractPage(empty))
        assertEquals(10, AgentInputValidator.extractPerPage(empty))
        assertEquals(1, AgentInputValidator.extractCount(empty))
        assertEquals(0, AgentInputValidator.extractMaxImages(empty))
        assertEquals(512, AgentInputValidator.extractImageWidthPx(empty))
        assertEquals(75, AgentInputValidator.extractQuality(empty))
        assertEquals(20, AgentInputValidator.extractLimit(empty))
        assertEquals(0, AgentInputValidator.extractOffset(empty))

        assertEquals(1, AgentInputValidator.clampPage(-10))
        assertEquals(42, AgentInputValidator.clampPage(42))

        assertEquals(1, AgentInputValidator.clampPerPage(0))
        assertEquals(20, AgentInputValidator.clampPerPage(100))

        assertEquals(1, AgentInputValidator.clampCount(0))
        assertEquals(10, AgentInputValidator.clampCount(25))

        assertEquals(0, AgentInputValidator.clampMaxImages(-1))
        assertEquals(3, AgentInputValidator.clampMaxImages(9))

        assertEquals(64, AgentInputValidator.clampImageWidthPx(16))
        assertEquals(1024, AgentInputValidator.clampImageWidthPx(4096))

        assertEquals(10, AgentInputValidator.clampQuality(1))
        assertEquals(85, AgentInputValidator.clampQuality(100))

        assertEquals(1, AgentInputValidator.clampLimit(0))
        assertEquals(50, AgentInputValidator.clampLimit(200))

        assertEquals(0, AgentInputValidator.clampOffset(-3))
        assertEquals(15, AgentInputValidator.clampOffset(15))
    }

    @Test
    fun `requireValidId extracts and validates from JsonObject`() {
        val validArgs = buildJsonObject { put("photo_id", "  abc_123  ") }
        val valid = assertIs<ValidationResult.Valid<String>>(AgentInputValidator.requireValidId(validArgs, "photo_id"))
        assertEquals("abc_123", valid.value)

        val missingArgs = buildJsonObject {}
        assertIs<ValidationResult.Invalid>(AgentInputValidator.requireValidId(missingArgs, "photo_id"))

        val traversalArgs = buildJsonObject { put("photo_id", "../etc/passwd") }
        assertIs<ValidationResult.Invalid>(AgentInputValidator.requireValidId(traversalArgs, "photo_id"))
    }

    @Test
    fun `fromAppError marks 429 and 403 as rate limit cooldown triggers`() {
        val tooMany = AgentResponse.fromAppError(AppError.Server(429))
        assertTrue(tooMany.triggersRateLimitCooldown)
        assertEquals("SERVER_429", tooMany.errorCode)

        val forbidden = AgentResponse.fromAppError(AppError.Server(403))
        assertTrue(forbidden.triggersRateLimitCooldown)
        assertEquals("SERVER_403", forbidden.errorCode)

        val internal = AgentResponse.fromAppError(AppError.Server(500))
        assertFalse(internal.triggersRateLimitCooldown)

        val notFound = AgentResponse.fromAppError(AppError.NotFound)
        assertFalse(notFound.triggersRateLimitCooldown)
        assertEquals("NOT_FOUND", notFound.errorCode)
    }

    @Test
    fun `include_images true without max_images defaults to 1 and respects explicit max_images`() {
        val includeOnly = buildJsonObject { put("include_images", true) }
        assertEquals(1, AgentInputValidator.extractMaxImages(includeOnly))

        val includeWithZero =
            buildJsonObject {
                put("include_images", true)
                put("max_images", 0)
            }
        assertEquals(0, AgentInputValidator.extractMaxImages(includeWithZero))

        val includeWithClamped =
            buildJsonObject {
                put("include_images", true)
                put("max_images", 10)
            }
        assertEquals(3, AgentInputValidator.extractMaxImages(includeWithClamped))
    }

    @Test
    fun `enum validators handle absent valid and invalid values`() {
        val empty = buildJsonObject {}
        assertIs<OptionalValidationResult.Absent>(AgentInputValidator.validateOrderBy(empty))
        assertIs<OptionalValidationResult.Absent>(AgentInputValidator.validateColor(empty))
        assertIs<OptionalValidationResult.Absent>(AgentInputValidator.validateOrientation(empty))
        assertIs<OptionalValidationResult.Absent>(AgentInputValidator.validateContentFilter(empty))

        val validArgs =
            buildJsonObject {
                put("order_by", "latest")
                put("color", "black_and_white")
                put("orientation", "LANDSCAPE")
                put("content_filter", "high")
            }
        assertEquals(
            UnsplashOrderBy.LATEST,
            assertIs<OptionalValidationResult.Valid<UnsplashOrderBy>>(
                AgentInputValidator.validateOrderBy(validArgs),
            ).value,
        )
        assertEquals(
            UnsplashColor.BLACK_AND_WHITE,
            assertIs<OptionalValidationResult.Valid<UnsplashColor>>(
                AgentInputValidator.validateColor(validArgs),
            ).value,
        )
        assertEquals(
            UnsplashOrientation.LANDSCAPE,
            assertIs<OptionalValidationResult.Valid<UnsplashOrientation>>(
                AgentInputValidator.validateOrientation(validArgs),
            ).value,
        )
        assertEquals(
            UnsplashContentFilter.HIGH,
            assertIs<OptionalValidationResult.Valid<UnsplashContentFilter>>(
                AgentInputValidator.validateContentFilter(validArgs),
            ).value,
        )

        val invalidArgs =
            buildJsonObject {
                put("order_by", "popular")
                put("color", "chartreuse")
                put("orientation", "diagonal")
                put("content_filter", "medium")
            }
        assertIs<OptionalValidationResult.Invalid>(AgentInputValidator.validateOrderBy(invalidArgs))
        assertIs<OptionalValidationResult.Invalid>(AgentInputValidator.validateColor(invalidArgs))
        assertIs<OptionalValidationResult.Invalid>(AgentInputValidator.validateOrientation(invalidArgs))
        assertIs<OptionalValidationResult.Invalid>(AgentInputValidator.validateContentFilter(invalidArgs))
    }
}
