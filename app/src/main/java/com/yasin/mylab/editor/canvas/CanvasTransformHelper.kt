package com.yasin.mylab.editor.canvas

import com.yasin.mylab.editor.model.DrawLayer
import com.yasin.mylab.editor.model.PainterProject
import kotlin.math.roundToInt

object CanvasTransformHelper {

    /**
     * Crops the project canvas to [leftPx, topPx, rightPx, bottomPx] and shifts all layers & strokes
     * so visual content stays cleanly anchored inside the cropped region.
     */
    fun cropCanvas(project: PainterProject, leftPx: Int, topPx: Int, rightPx: Int, bottomPx: Int) {
        val l = leftPx.coerceIn(0, project.width - 64)
        val t = topPx.coerceIn(0, project.height - 64)
        val r = rightPx.coerceIn(l + 64, project.width)
        val b = bottomPx.coerceIn(t + 64, project.height)
        val newW = (r - l).coerceAtLeast(64)
        val newH = (b - t).coerceAtLeast(64)

        project.width = newW
        project.height = newH
        for (layer in project.layers) {
            if (layer is DrawLayer) {
                for (s in layer.strokes) {
                    for (i in s.points.indices) {
                        val (px, py) = s.points[i]
                        s.points[i] = (px - l) to (py - t)
                    }
                }
            } else {
                layer.x -= l.toFloat()
                layer.y -= t.toFloat()
            }
        }
    }

    /**
     * Center-crops the current canvas to match the target aspect ratio [targetRatioW : targetRatioH].
     */
    fun cropToAspectRatio(project: PainterProject, targetRatioW: Float, targetRatioH: Float) {
        val curW = project.width.toFloat()
        val curH = project.height.toFloat()
        val curRatio = curW / curH
        val targetRatio = targetRatioW / targetRatioH
        val (newW, newH) = if (curRatio > targetRatio) {
            (curH * targetRatio).roundToInt() to project.height
        } else {
            project.width to (curW / targetRatio).roundToInt()
        }
        val left = (project.width - newW) / 2
        val top = (project.height - newH) / 2
        cropCanvas(project, left, top, left + newW, top + newH)
    }

    /**
     * Rotates the entire canvas 90 degrees clockwise (or counter-clockwise if [clockwise] is false),
     * updating width/height, layer coordinates, rotations, draw strokes, and background rotation.
     */
    fun rotateCanvas90(project: PainterProject, clockwise: Boolean) {
        val oldW = project.width.toFloat()
        val oldH = project.height.toFloat()
        project.width = oldH.toInt()
        project.height = oldW.toInt()

        project.background.bgRotation = (project.background.bgRotation + if (clockwise) 90f else 270f) % 360f
        if (project.background.mode == com.yasin.mylab.editor.model.BackgroundMode.GRADIENT) {
            project.background.gradientAngle = (project.background.gradientAngle + if (clockwise) 90f else 270f) % 360f
        }

        for (layer in project.layers) {
            if (layer is DrawLayer) {
                for (s in layer.strokes) {
                    for (i in s.points.indices) {
                        val (px, py) = s.points[i]
                        s.points[i] = if (clockwise) {
                            (oldH - py) to px
                        } else {
                            py to (oldW - px)
                        }
                    }
                }
            } else {
                val ox = layer.x
                val oy = layer.y
                if (clockwise) {
                    layer.x = oldH - oy
                    layer.y = ox
                    layer.rotation = (layer.rotation + 90f) % 360f
                } else {
                    layer.x = oy
                    layer.y = oldW - ox
                    layer.rotation = (layer.rotation - 90f + 360f) % 360f
                }
            }
        }
    }

    fun rotateCanvas180(project: PainterProject) {
        rotateCanvas90(project, clockwise = true)
        rotateCanvas90(project, clockwise = true)
    }

    fun flipCanvasHorizontal(project: PainterProject) {
        val w = project.width.toFloat()
        project.background.bgFlipH = !project.background.bgFlipH
        for (layer in project.layers) {
            if (layer is DrawLayer) {
                for (s in layer.strokes) {
                    for (i in s.points.indices) {
                        val (px, py) = s.points[i]
                        s.points[i] = (w - px) to py
                    }
                }
            } else {
                layer.x = w - layer.x
            }
        }
    }

    fun flipCanvasVertical(project: PainterProject) {
        val h = project.height.toFloat()
        project.background.bgFlipV = !project.background.bgFlipV
        for (layer in project.layers) {
            if (layer is DrawLayer) {
                for (s in layer.strokes) {
                    for (i in s.points.indices) {
                        val (px, py) = s.points[i]
                        s.points[i] = px to (h - py)
                    }
                }
            } else {
                layer.y = h - layer.y
            }
        }
    }
}
