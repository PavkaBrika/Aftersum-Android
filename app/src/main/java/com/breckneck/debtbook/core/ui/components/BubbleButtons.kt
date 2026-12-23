package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.theme.BubbleContainer
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.LocalBubbleContainer
import com.breckneck.debtbook.core.ui.theme.bubbleColors

internal val bubbleAddFabSize = 56.dp

@Composable
internal fun BubbleAddFab(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    pulse: Boolean = false,
    cornerRadius: Dp = 16.dp,
) {
    val colors = bubbleColors()
    val shape = RoundedCornerShape(cornerRadius)
    val elevation = FloatingActionButtonDefaults.elevation(defaultElevation = BubbleElevation.Floating)
    val outline = if (pulse) firstEntryFabOutline(colors.action, cornerRadius) else Modifier
    val interactions = rememberButtonInteractions()
    if (showLabel) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            interactionSource = interactions,
            modifier = modifier.buttonPressScale(interactions).then(outline),
            elevation = elevation,
            shape = shape,
            containerColor = colors.action,
            contentColor = colors.onAction,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    } else {
        FloatingActionButton(
            onClick = onClick,
            interactionSource = interactions,
            modifier = modifier.size(bubbleAddFabSize).buttonPressScale(interactions).then(outline),
            elevation = elevation,
            shape = shape,
            containerColor = colors.action,
            contentColor = colors.onAction,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = label)
        }
    }
}

@Composable
private fun firstEntryFabOutline(color: Color, radius: Dp): Modifier {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!LocalRouteActive.current || lifecycle != Lifecycle.State.RESUMED ||
        !LocalContext.current.screenAnimationsEnabled()
    ) return Modifier

    val transition = rememberInfiniteTransition(label = "First entry button outline")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing)),
        label = "Outline expansion",
    )
    return Modifier.drawBehind {
        val expansion = 10.dp.toPx() * progress
        drawRoundRect(
            color = color.copy(alpha = .50f * (1f - progress)),
            topLeft = Offset(-expansion, -expansion),
            size = Size(size.width + 2 * expansion, size.height + 2 * expansion),
            cornerRadius = CornerRadius(radius.toPx() + expansion),
            style = Stroke(1.5.dp.toPx()),
        )
    }
}

@Composable
internal fun BubbleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(
        containerColor = bubbleColors().action,
        contentColor = bubbleColors().onAction,
    ),
    content: @Composable RowScope.() -> Unit,
) {
    val flat = LocalBubbleContainer.current != BubbleContainer.Screen
    val interactions = rememberButtonInteractions()
    Button(
        interactionSource = interactions,
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).buttonPressScale(interactions),
        enabled = enabled,
        shape = RoundedCornerShape(28.dp),
        colors = colors,
        elevation = if (flat) null else ButtonDefaults.buttonElevation(
            defaultElevation = BubbleElevation.Control,
            pressedElevation = BubbleElevation.Card,
        ),
        content = content,
    )
}

@Composable
internal fun BubbleOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = bubbleColors()
    val raised = enabled && LocalBubbleContainer.current == BubbleContainer.Screen
    val shape = ButtonDefaults.outlinedShape
    val interactions = rememberButtonInteractions()
    OutlinedButton(
        interactionSource = interactions,
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).buttonPressScale(interactions).then(
            if (raised) Modifier.shadow(BubbleElevation.Card, shape, clip = false) else Modifier,
        ),
        enabled = enabled,
        shape = shape,
        border = BorderStroke(1.dp, colors.border),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.paper, contentColor = colors.muted),
        content = content,
    )
}

@Composable
internal fun BubbleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    diameter: Dp = 48.dp,
    containerColor: Color = bubbleColors().paper,
    content: @Composable () -> Unit,
) {
    val colors = bubbleColors()
    val raised = enabled && LocalBubbleContainer.current != BubbleContainer.RaisedCard
    val touchSize = diameter.coerceAtLeast(48.dp)
    // Draw outside IconButton's clip, inset to the visible circle for smaller icons.
    val shadow = if (raised) {
        Modifier.dropShadow(CircleShape, BubbleElevation.pillShadow(spread = (diameter - touchSize) / 2))
    } else Modifier
    val interactions = rememberButtonInteractions()
    IconButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactions,
        modifier = modifier.size(touchSize).buttonPressScale(interactions).then(shadow),
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = colors.ink,
            border = BorderStroke(1.dp, colors.border),
        ) {
            Box(Modifier.size(diameter), contentAlignment = Alignment.Center) { content() }
        }
    }
}
