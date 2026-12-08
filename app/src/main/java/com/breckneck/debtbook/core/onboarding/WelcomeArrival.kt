package com.breckneck.debtbook.core.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color

private const val ArtworkArrivalEnd = 1750
private const val PanelDuration = 1020
private const val WelcomeDuration = ArtworkArrivalEnd + PanelDuration

internal class WelcomeArrival(play: Boolean) {
    private val clock = Animatable(if (play) 0f else WelcomeDuration.toFloat())

    val fill get() = phase(0, 540)
    val mark get() = phase(540, 1390)
    val innerOrbit get() = phase(620, 1510)
    val outerOrbit get() = phase(725, 1625)
    val largeStar get() = phase(880, 1620)
    val smallStar get() = phase(1010, ArtworkArrivalEnd)
    val panel get() = phase(ArtworkArrivalEnd, WelcomeDuration)

    suspend fun play() {
        clock.animateTo(WelcomeDuration.toFloat(), tween(WelcomeDuration, easing = LinearEasing))
    }

    private fun phase(start: Int, end: Int): Float =
        FirstRunMotionEasing.transform(((clock.value - start) / (end - start)).coerceIn(0f, 1f))
}

internal fun Modifier.welcomeBackground(arrival: WelcomeArrival, launch: Color, hero: Color) = drawBehind {
    val fill = arrival.fill
    if (fill == 1f) {
        drawRect(hero)
    } else {
        drawRect(launch)
        drawCircle(hero, radius = center.getDistance() * fill)
    }
}
