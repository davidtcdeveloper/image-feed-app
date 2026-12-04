package com.example.imagefeed.android.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath

const val APERTURE_VERTEX_COUNT: Int = 8
const val SCALLOP_VERTEX_COUNT: Int = 10

private const val POLYGON_CENTER_OFFSET = 0.5f

private fun buildTransformedPolygonOutline(
    path: Path,
    size: Size,
    rotationDegrees: Float,
): Outline {
    val matrix =
        Matrix().apply {
            scale(x = size.width, y = size.height)
            if (rotationDegrees != 0f) {
                translate(x = POLYGON_CENTER_OFFSET, y = POLYGON_CENTER_OFFSET)
                rotateZ(rotationDegrees)
                translate(x = -POLYGON_CENTER_OFFSET, y = -POLYGON_CENTER_OFFSET)
            }
        }
    path.transform(matrix)
    path.translate(size.center - path.getBounds().center)
    return Outline.Generic(path)
}

/**
 * [Shape] backed by a normalized [RoundedPolygon] scaled and centered to the layout bounds.
 */
class PolygonShape(
    polygon: RoundedPolygon,
    private val rotationDegrees: Float = 0f,
) : Shape {
    private val normalizedPolygon = polygon.normalized()
    private val basePath: Path by lazy {
        android.graphics
            .Path()
            .also { path -> normalizedPolygon.toPath(path) }
            .asComposePath()
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect.Zero)
        }
        val path = Path().apply { addPath(basePath) }
        return buildTransformedPolygonOutline(
            path = path,
            size = size,
            rotationDegrees = rotationDegrees,
        )
    }
}

/**
 * [Shape] that interpolates smoothly between two normalized [RoundedPolygon]s using [Morph].
 */
class MorphPolygonShape(
    private val morph: Morph,
    private val percentage: Float,
    private val rotationDegrees: Float = 0f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect.Zero)
        }
        val clampedProgress = percentage.coerceIn(0f, 1f)
        val path = morph.toPath(progress = clampedProgress).asComposePath()
        return buildTransformedPolygonOutline(
            path = path,
            size = size,
            rotationDegrees = rotationDegrees,
        )
    }
}

val Shapes =
    Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

private const val APERTURE_REST_CORNER_RADIUS = 0.28f
private const val APERTURE_ACTIVE_INNER_RADIUS = 0.78f
private const val APERTURE_ACTIVE_CORNER_RADIUS = 0.24f
private const val SCALLOP_INNER_RADIUS = 0.84f
private const val SCALLOP_CORNER_RADIUS = 0.45f
private const val SQUIRCLE_CORNER_RADIUS = 0.30f

/**
 * Semantic [RoundedPolygon] and [Shape] tokens reserved strictly for micro-controls,
 * badges, and empty-state backdrops (never for clipping photographs).
 */
object ExpressiveShapeTokens {
    val ApertureRestPolygon: RoundedPolygon =
        RoundedPolygon(
            numVertices = APERTURE_VERTEX_COUNT,
            rounding = CornerRounding(radius = APERTURE_REST_CORNER_RADIUS),
        ).normalized()

    val ApertureActivePolygon: RoundedPolygon =
        RoundedPolygon
            .star(
                numVerticesPerRadius = APERTURE_VERTEX_COUNT,
                innerRadius = APERTURE_ACTIVE_INNER_RADIUS,
                rounding = CornerRounding(radius = APERTURE_ACTIVE_CORNER_RADIUS),
            ).normalized()

    val SoftScallopPolygon: RoundedPolygon =
        RoundedPolygon
            .star(
                numVerticesPerRadius = SCALLOP_VERTEX_COUNT,
                innerRadius = SCALLOP_INNER_RADIUS,
                rounding = CornerRounding(radius = SCALLOP_CORNER_RADIUS),
            ).normalized()

    val SquirclePolygon: RoundedPolygon =
        RoundedPolygon(
            numVertices = 4,
            rounding = CornerRounding(radius = SQUIRCLE_CORNER_RADIUS),
        ).normalized()

    val ApertureRestShape: Shape = PolygonShape(ApertureRestPolygon)
    val SoftScallopShape: Shape = PolygonShape(SoftScallopPolygon)
    val SquircleShape: Shape = PolygonShape(SquirclePolygon)
}
