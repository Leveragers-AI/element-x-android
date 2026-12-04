/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.timeline.model.event.LeveragersFileType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayout
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayoutData

/**
 * Leveragers: a file card as on Element Web and in the iOS app, a small sheet whose coloured band names the file's
 * type beside its name and size. The bubble around it takes the canvas colour with a fine border (TimelineItemEventRow).
 */
@Composable
fun LeveragersFileCard(
    fileType: LeveragersFileType,
    filename: String,
    fileSize: String?,
    isLoading: Boolean,
    onContentLayoutChange: (ContentAvoidingLayoutData) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = 12.dp
    Row(
        // A little more than the bubble's padding, as on iOS.
        modifier = modifier
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        if (isLoading) {
            Box(modifier = Modifier.size(FileIconWidth, FileIconHeight), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = ElementTheme.colors.iconPrimary)
            }
        } else {
            FileTypeIcon(fileType = fileType)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = filename,
                color = ElementTheme.colors.textPrimary,
                style = ElementTheme.typography.fontBodyLgMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = if (fileSize == null) {
                    ContentAvoidingLayout.measureLastTextLine(onContentLayoutChange = onContentLayoutChange, extraWidth = FileIconWidth + spacing)
                } else {
                    {}
                },
            )
            if (fileSize != null) {
                Text(
                    text = fileSize,
                    color = ElementTheme.colors.textSecondary,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = ContentAvoidingLayout.measureLastTextLine(
                        onContentLayoutChange = onContentLayoutChange,
                        extraWidth = FileIconWidth + spacing,
                    ),
                )
            }
        }
    }
}

/** A small sheet with a folded corner, drawn like Element Web's 40 × 48 SVG, its coloured band naming the type. */
@Composable
private fun FileTypeIcon(fileType: LeveragersFileType) {
    val sheetColor = ElementTheme.colors.bgCanvasDefault
    val foldColor = ElementTheme.colors.bgSubtleSecondary
    val lineColor = ElementTheme.colors.borderInteractiveSecondary
    val darkLineColor = ElementTheme.colors.iconQuaternary
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember(fileType.label) {
        TextStyle(
            color = Color.White,
            fontSize = if (fileType.label.length > 3) 7.5.sp else 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp,
        )
    }
    Canvas(modifier = Modifier.size(FileIconWidth, FileIconHeight)) {
        // The SVG's units, in dp.
        val unit = 1.dp.toPx()
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun rect(left: Float, top: Float, right: Float, bottom: Float) = Rect(at(left, top), at(right, bottom))

        val sheet = Path().apply {
            moveTo(6f * unit, 0.5f * unit)
            lineTo(26.3f * unit, 0.5f * unit)
            lineTo(39.5f * unit, 13.7f * unit)
            arcTo(rect(26.5f, 34.5f, 39.5f, 47.5f), 0f, 90f, false)
            arcTo(rect(0.5f, 36.5f, 11.5f, 47.5f), 90f, 90f, false)
            arcTo(rect(0.5f, 0.5f, 11.5f, 11.5f), 180f, 90f, false)
            close()
        }
        val fold = Path().apply {
            moveTo(26f * unit, 0.5f * unit)
            arcTo(rect(26f, 4.5f, 35f, 13.5f), 180f, -90f, false)
            lineTo(39.5f * unit, 13.5f * unit)
            close()
        }
        drawPath(sheet, sheetColor)
        drawPath(fold, foldColor)
        drawPath(sheet, lineColor, style = Stroke(width = unit))
        drawPath(fold, lineColor, style = Stroke(width = unit))
        drawRoundRect(darkLineColor, topLeft = at(7f, 18f), size = Size(16f * unit, 3f * unit), cornerRadius = CornerRadius(1.5f * unit))
        drawRoundRect(lineColor, topLeft = at(7f, 24f), size = Size(22f * unit, 3f * unit), cornerRadius = CornerRadius(1.5f * unit))
        val band = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = rect(0f, 34f, 40f, 48f),
                    bottomLeft = CornerRadius(6f * unit),
                    bottomRight = CornerRadius(6f * unit),
                )
            )
        }
        drawPath(band, fileType.color)
        val label = textMeasurer.measure(fileType.label, labelStyle)
        drawText(label, topLeft = at(20f, 41f) - Offset(label.size.width / 2f, label.size.height / 2f))
    }
}

private val FileIconWidth = 40.dp
private val FileIconHeight = 48.dp

@PreviewsDayNight
@Composable
internal fun LeveragersFileCardPreview() = ElementPreview {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("rapport.pdf", "notes.md", "export-crm.csv", "agents.json", "page.html", "devis.docx", "archive.zip", "relance-devis.py")
            .forEach { filename ->
                LeveragersFileCard(
                    fileType = LeveragersFileType.from(filename, mimeType = null)!!,
                    filename = filename,
                    fileSize = "12 KB",
                    isLoading = false,
                    onContentLayoutChange = {},
                )
            }
    }
}
