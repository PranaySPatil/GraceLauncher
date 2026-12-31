package com.galaxyrio.gracelauncher.ui.draw

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal class LetterTemplate(val letter: Char, val strokes: List<List<StrokePoint>>)

/**
 * Print capitals A-Z as polylines in a 0..1 box, y down. Stroke order and direction are irrelevant
 * to the $P matcher, so each stroke is written in whichever direction is shortest to type.
 * I has a second, serif shape.
 */
internal object LetterTemplates {
    private fun s(vararg xy: Float): List<StrokePoint> = List(xy.size / 2) { StrokePoint(xy[it * 2], xy[it * 2 + 1]) }

    /** Elliptical arc in degrees, counter-clockwise on screen (0 = right, 90 = top). */
    private fun arc(cx: Float, cy: Float, rx: Float, ry: Float, from: Int, to: Int): List<StrokePoint> {
        val steps = 16
        return List(steps + 1) {
            val a = (from + (to - from) * it / steps.toFloat()) * PI / 180.0
            StrokePoint((cx + rx * cos(a)).toFloat(), (cy - ry * sin(a)).toFloat())
        }
    }

    private fun t(letter: Char, vararg strokes: List<StrokePoint>) = LetterTemplate(letter, strokes.toList())

    private val bowlP = s(0f, 0f, .55f, 0f, .85f, .1f, .95f, .28f, .85f, .46f, .55f, .56f, 0f, .56f)

    val all: List<LetterTemplate> = listOf(
        t('A', s(0f, 1f, .5f, 0f, 1f, 1f), s(.2f, .65f, .8f, .65f)),
        t('B', s(0f, 0f, 0f, 1f), s(0f, 0f, .6f, 0f, .85f, .1f, .9f, .26f, .78f, .42f, .55f, .5f, 0f, .5f),
            s(.55f, .5f, .85f, .6f, .95f, .76f, .85f, .92f, .6f, 1f, 0f, 1f)),
        t('C', arc(.55f, .5f, .5f, .5f, 45, 315)),
        t('D', s(0f, 0f, 0f, 1f), s(0f, 0f, .5f, 0f, .82f, .18f, .95f, .5f, .82f, .82f, .5f, 1f, 0f, 1f)),
        t('E', s(1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f), s(0f, .5f, .75f, .5f)),
        t('F', s(1f, 0f, 0f, 0f, 0f, 1f), s(0f, .5f, .75f, .5f)),
        t('G', arc(.5f, .5f, .5f, .5f, 35, 360) + s(.5f, .5f)),
        t('H', s(0f, 0f, 0f, 1f), s(1f, 0f, 1f, 1f), s(0f, .5f, 1f, .5f)),
        t('I', s(.5f, 0f, .5f, 1f)),
        t('I', s(.25f, 0f, .75f, 0f), s(.5f, 0f, .5f, 1f), s(.25f, 1f, .75f, 1f)),
        t('J', s(.8f, 0f, .8f, .7f, .7f, .9f, .5f, 1f, .25f, .95f, .1f, .75f)),
        t('K', s(0f, 0f, 0f, 1f), s(1f, 0f, 0f, .58f, 1f, 1f)),
        t('L', s(0f, 0f, 0f, 1f, .8f, 1f)),
        t('M', s(0f, 1f, 0f, 0f, .5f, .65f, 1f, 0f, 1f, 1f)),
        t('N', s(0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)),
        t('O', arc(.5f, .5f, .5f, .5f, 90, 450)),
        t('P', s(0f, 0f, 0f, 1f), bowlP),
        t('Q', arc(.5f, .45f, .5f, .45f, 90, 450), s(.6f, .65f, 1f, 1f)),
        t('R', s(0f, 0f, 0f, 1f), bowlP, s(.45f, .56f, 1f, 1f)),
        t('S', s(.9f, .15f, .7f, .03f, .4f, 0f, .15f, .1f, .1f, .28f, .3f, .45f, .55f, .52f,
            .85f, .65f, .92f, .82f, .75f, .97f, .45f, 1f, .15f, .92f, .05f, .8f)),
        t('T', s(0f, 0f, 1f, 0f), s(.5f, 0f, .5f, 1f)),
        t('U', s(0f, 0f, 0f, .7f, .15f, .92f, .5f, 1f, .85f, .92f, 1f, .7f, 1f, 0f)),
        t('V', s(0f, 0f, .5f, 1f, 1f, 0f)),
        t('W', s(0f, 0f, .25f, 1f, .5f, .4f, .75f, 1f, 1f, 0f)),
        t('X', s(0f, 0f, 1f, 1f), s(1f, 0f, 0f, 1f)),
        t('Y', s(0f, 0f, .5f, .5f, 1f, 0f), s(.5f, .5f, .5f, 1f)),
        t('Z', s(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)),
    )
}
