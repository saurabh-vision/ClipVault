package com.clipvault.app.features.stats

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/**
 * Pure 1080x1350 bitmap drawing renderer for privacy and stats share cards.
 * Uses only [android.graphics.Canvas] and standard system fonts; safe on API 26+.
 */
object ShareCardRenderer {

    const val CARD_WIDTH = 1080
    const val CARD_HEIGHT = 1350

    private const val PADDING_X = 72f
    private const val CARD_CORNER_RADIUS = 40f
    private const val TILE_CORNER_RADIUS = 24f

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun render(plan: CardDrawPlan): Bitmap {
        val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Draw Background
        canvas.drawColor(plan.backgroundColor)

        // 2. Main Surface Card
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.surfaceColor
            style = Paint.Style.FILL
        }
        val cardRect = RectF(
            PADDING_X,
            80f,
            CARD_WIDTH - PADDING_X,
            CARD_HEIGHT - 80f,
        )
        canvas.drawRoundRect(cardRect, CARD_CORNER_RADIUS, CARD_CORNER_RADIUS, surfacePaint)

        // Text & Accent Paints
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.textColor
            textSize = 58f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.secondaryTextColor
            textSize = 32f
            typeface = Typeface.DEFAULT
        }

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.primaryColor
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.textColor
            textSize = 34f
            typeface = Typeface.DEFAULT
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.secondaryTextColor
            textSize = 26f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }

        var currentY = 180f

        // 3. Badge Pill
        plan.badge?.let { badgeText ->
            val badgeWidth = badgePaint.measureText(badgeText) + 40f
            val badgeHeight = 44f
            val badgeRect = RectF(
                PADDING_X + 48f,
                currentY,
                PADDING_X + 48f + badgeWidth,
                currentY + badgeHeight,
            )
            val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = plan.primaryColor
                alpha = 38 // ~15% opacity
            }
            canvas.drawRoundRect(badgeRect, 22f, 22f, badgeBgPaint)
            canvas.drawText(badgeText, PADDING_X + 68f, currentY + 31f, badgePaint)
            currentY += 80f
        }

        // 4. Title & Subtitle
        canvas.drawText(plan.title, PADDING_X + 48f, currentY, titlePaint)
        currentY += 50f

        plan.subtitle?.let {
            canvas.drawText(it, PADDING_X + 48f, currentY, subtitlePaint)
            currentY += 60f
        }

        // Horizontal Accent Divider
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = plan.primaryColor
            alpha = 60
            strokeWidth = 3f
        }
        canvas.drawLine(
            PADDING_X + 48f,
            currentY,
            CARD_WIDTH - PADDING_X - 48f,
            currentY,
            dividerPaint,
        )
        currentY += 60f

        // 5. Content Rendering
        when (plan.type) {
            ShareCardType.PRIVACY -> {
                val checkmarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = plan.primaryColor
                    textSize = 36f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }

                plan.lines.forEach { line ->
                    canvas.drawText("✓", PADDING_X + 48f, currentY, checkmarkPaint)
                    canvas.drawText(line, PADDING_X + 104f, currentY, bodyPaint)
                    currentY += 82f
                }
            }
            ShareCardType.STATS -> {
                // Render 2-column tiles
                val tileWidth = (CARD_WIDTH - (PADDING_X * 2f) - (48f * 2f) - 28f) / 2f
                val tileHeight = 150f
                val tileBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = plan.backgroundColor
                    style = Paint.Style.FILL
                }
                val tileValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = plan.primaryColor
                    textSize = 50f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val tileLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = plan.secondaryTextColor
                    textSize = 26f
                    typeface = Typeface.DEFAULT
                }

                plan.statTiles.chunked(2).forEach { row ->
                    row.forEachIndexed { colIndex, (label, value) ->
                        val left = PADDING_X + 48f + (colIndex * (tileWidth + 28f))
                        val tileRect = RectF(left, currentY, left + tileWidth, currentY + tileHeight)
                        canvas.drawRoundRect(tileRect, TILE_CORNER_RADIUS, TILE_CORNER_RADIUS, tileBgPaint)

                        canvas.drawText(value, left + 28f, currentY + 68f, tileValuePaint)
                        canvas.drawText(label, left + 28f, currentY + 114f, tileLabelPaint)
                    }
                    currentY += tileHeight + 24f
                }
            }
        }

        // 6. Footer Text
        val footerY = CARD_HEIGHT - 130f
        canvas.drawText(plan.footer, CARD_WIDTH / 2f, footerY, footerPaint)

        return bitmap
    }
}

