package com.linksaver.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.linksaver.app.core.Platform
import com.linksaver.app.ui.theme.LinkSaverDesign

/**
 * Apple HIG-style building blocks built on Compose Foundation only.
 *
 * Visual rules borrowed from the Human Interface Guidelines:
 *  - system colours for light/dark appearance,
 *  - 26 pt inset-grouped cards, hairline separators, capsule buttons and controls,
 *  - 44 pt minimum hit targets, soft shadows instead of Material elevation,
 *  - tinted/filled button hierarchy, spring press feedback and smooth colour changes.
 */
private val CardShape = RoundedCornerShape(26.dp)
private val PillShape = RoundedCornerShape(percent = 50)
private val AlertShape = RoundedCornerShape(28.dp)

@Composable
fun IOSText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = maxLines,
        overflow = overflow
    )
}

/** Renders a vector icon with a single tint, independent of Material theming. */
@Composable
fun IOSIcon(
    imageVector: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    Image(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier,
        colorFilter = ColorFilter.tint(tint)
    )
}

@Composable
fun IOSLargeTitleHeader(title: String, subtitle: String, modifier: Modifier = Modifier) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Column(modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
        IOSText(text = title, style = type.largeTitle, color = colors.label)
        Spacer(Modifier.height(2.dp))
        IOSText(text = subtitle, style = type.subheadline, color = colors.secondaryLabel)
    }
}

@Composable
fun IOSSectionHeader(text: String, modifier: Modifier = Modifier) {
    IOSText(
        text = text,
        style = LinkSaverDesign.type.footnote.copy(fontWeight = FontWeight.Medium),
        color = LinkSaverDesign.colors.secondaryLabel,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp)
    )
}

@Composable
fun IOSSectionFooter(text: String, modifier: Modifier = Modifier) {
    IOSText(
        text = text,
        style = LinkSaverDesign.type.footnote,
        color = LinkSaverDesign.colors.secondaryLabel,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp)
    )
}

/** Inset grouped card: white in light mode, #1C1C1E in dark mode, 26 pt corner radius. */
@Composable
fun IOSSectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = CardShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.07f),
                spotColor = Color.Black.copy(alpha = 0.07f)
            )
            .clip(CardShape)
            .background(LinkSaverDesign.colors.card),
        content = content
    )
}

@Composable
fun IOSDivider(indent: Dp = 16.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = indent)
            .height(0.5.dp)
            .background(LinkSaverDesign.colors.separator)
    )
}

/** Filled blue button (iOS prominent button), e.g. "解析链接" / "下载所选". */
@Composable
fun IOSPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    height: Dp = 52.dp
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickable = enabled && !loading
    val background by animateColorAsState(
        targetValue = when {
            loading -> colors.blue
            !enabled -> colors.blue.copy(alpha = 0.35f)
            pressed -> colors.blue.copy(alpha = 0.82f)
            else -> colors.blue
        },
        animationSpec = tween(durationMillis = 150),
        label = "primaryBackground"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && clickable) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "primaryScale"
    )
    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PillShape)
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = clickable,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            IOSSpinner(modifier = Modifier.size(18.dp), color = colors.onAccent, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            IOSIcon(imageVector = icon, tint = colors.onAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        IOSText(
            text = text,
            style = type.button,
            color = colors.onAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Tinted gray button (iOS gray button) with blue label; 44 pt minimum height. */
@Composable
fun IOSTintedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 44.dp
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background by animateColorAsState(
        targetValue = when {
            !enabled -> colors.secondaryFill
            pressed -> colors.fill
            else -> colors.secondaryFill
        },
        animationSpec = tween(durationMillis = 150),
        label = "tintedBackground"
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tintedScale"
    )
    val contentColor = if (enabled) colors.blue else colors.gray.copy(alpha = 0.6f)
    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PillShape)
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            IOSIcon(imageVector = icon, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        IOSText(
            text = text,
            style = type.body.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Borderless blue text button, still respecting the 44 pt hit target. */
@Composable
fun IOSInlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color? = null
) {
    val colors = LinkSaverDesign.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "inlineScale"
    )
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PillShape)
            .background(if (pressed) colors.fill else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        IOSText(
            text = text,
            style = LinkSaverDesign.type.subheadline.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) (color ?: colors.blue) else colors.gray,
            maxLines = 1
        )
    }
}

/** Circular selection control used in lists (blue filled circle + white check when selected). */
@Composable
fun IOSCheckCircle(
    checked: Boolean,
    modifier: Modifier = Modifier,
    partial: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val colors = LinkSaverDesign.colors
    val interaction = remember { MutableInteractionSource() }
    val activeColor by animateColorAsState(
        targetValue = if (enabled) colors.blue else colors.blue.copy(alpha = 0.35f),
        animationSpec = tween(durationMillis = 180),
        label = "checkActive"
    )
    val fillAlpha by animateFloatAsState(
        targetValue = if (checked || partial) 1f else 0f,
        animationSpec = tween(durationMillis = 170),
        label = "checkFill"
    )
    val checkAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "checkMark"
    )
    val scale by animateFloatAsState(
        targetValue = if (checked || partial) 1f else 0.94f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "checkScale"
    )
    val clickModifier = if (onClick != null) {
        Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onClick
            )
    } else {
        Modifier
    }
    Box(
        modifier = modifier.size(44.dp).then(clickModifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(23.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            val w = size.width
            val h = size.height
            val radius = w.coerceAtMost(h) / 2f
            if (fillAlpha > 0f) {
                drawCircle(
                    color = activeColor.copy(alpha = fillAlpha),
                    radius = radius
                )
            }
            if (fillAlpha < 1f) {
                drawCircle(
                    color = colors.controlStroke.copy(
                        alpha = (1f - fillAlpha) * (if (enabled) 1f else 0.5f)
                    ),
                    radius = radius - 0.8.dp.toPx(),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
            if (checked && checkAlpha > 0f) {
                val check = Path().apply {
                    moveTo(w * 0.27f, h * 0.52f)
                    lineTo(w * 0.43f, h * 0.68f)
                    lineTo(w * 0.74f, h * 0.34f)
                }
                drawPath(
                    path = check,
                    color = Color.White.copy(alpha = checkAlpha),
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            } else if (partial && fillAlpha > 0f) {
                drawLine(
                    color = Color.White.copy(alpha = fillAlpha),
                    start = Offset(w * 0.28f, h * 0.5f),
                    end = Offset(w * 0.72f, h * 0.5f),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/** Thin, rounded progress view; pass `null` for the indeterminate animation. */
@Composable
fun IOSProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp
) {
    val colors = LinkSaverDesign.colors
    val transition = rememberInfiniteTransition(label = "progress")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = LinearEasing)),
        label = "phase"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = progress ?: 0f,
        animationSpec = tween(durationMillis = 240),
        label = "progressFraction"
    )
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = colors.track, cornerRadius = radius)
        if (progress != null) {
            val fraction = animatedProgress.coerceIn(0f, 1f)
            if (fraction > 0f) {
                drawRoundRect(
                    color = colors.blue,
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = radius
                )
            }
        } else {
            val segment = size.width * 0.34f
            val start = (size.width + segment) * phase - segment
            clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                drawRoundRect(
                    color = colors.blue,
                    topLeft = Offset(start, 0f),
                    size = Size(segment, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
fun IOSSpinner(
    modifier: Modifier = Modifier,
    color: Color,
    strokeWidth: Dp = 2.dp
) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing)),
        label = "angle"
    )
    Canvas(modifier = modifier.graphicsLayer { rotationZ = angle }) {
        val stroke = strokeWidth.toPx()
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

private fun brandColor(platform: Platform): Color = when (platform) {
    Platform.WECHAT -> Color(0xFF07C160)
    Platform.XHS -> Color(0xFFFF2442)
    Platform.DOUYIN -> Color(0xFF161823)
}

/**
 * Rounded-square platform mark in the style of an iOS app icon. A character is used
 * instead of each platform's trademarked logo.
 */
@Composable
fun PlatformBadge(platform: Platform, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    val glyph = when (platform) {
        Platform.WECHAT -> "微"
        Platform.XHS -> "红"
        Platform.DOUYIN -> "抖"
    }
    val density = LocalDensity.current
    val glyphSize = with(density) { (size * 0.45f).toSp() }
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        brandColor(platform),
                        brandColor(platform).copy(alpha = 0.82f)
                    )
                )
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center
    ) {
        IOSText(
            text = glyph,
            style = LinkSaverDesign.type.caption2.copy(
                fontSize = glyphSize,
                lineHeight = glyphSize,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White,
            maxLines = 1
        )
    }
}

/**
 * iOS-style segmented control: pill track with a softly shadowed selected segment.
 * Used on the History tab and for the appearance picker in Settings.
 */
@Composable
fun IOSSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(colors.fill)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val segmentBackground by animateColorAsState(
                targetValue = if (selected) colors.card else Color.Transparent,
                animationSpec = tween(durationMillis = 200),
                label = "segmentBackground"
            )
            val segmentLabel by animateColorAsState(
                targetValue = if (selected) colors.label else colors.secondaryLabel,
                animationSpec = tween(durationMillis = 200),
                label = "segmentLabel"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .shadow(
                        elevation = if (selected) 4.dp else 0.dp,
                        shape = PillShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.12f),
                        spotColor = Color.Black.copy(alpha = 0.12f)
                    )
                    .clip(PillShape)
                    .background(segmentBackground)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                IOSText(
                    text = option,
                    style = type.subheadline.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = segmentLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Circular 44 pt icon button with spring press feedback, used for delete/clear actions. */
@Composable
fun IOSIconButton(
    imageVector: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    tint: Color,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true
) {
    val colors = LinkSaverDesign.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "iconButtonScale"
    )
    val background by animateColorAsState(
        targetValue = if (pressed && enabled) colors.fill else background,
        animationSpec = tween(durationMillis = 150),
        label = "iconButtonBackground"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        IOSIcon(
            imageVector = imageVector,
            tint = if (enabled) tint else colors.gray.copy(alpha = 0.5f),
            modifier = Modifier.size(iconSize),
            contentDescription = contentDescription
        )
    }
}

/** Friendly empty state with a soft circular icon plate. */
@Composable
fun IOSEmptyState(
    imageVector: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .shadow(
                    elevation = 10.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.06f),
                    spotColor = Color.Black.copy(alpha = 0.06f)
                )
                .clip(CircleShape)
                .background(colors.card),
            contentAlignment = Alignment.Center
        ) {
            IOSIcon(
                imageVector = imageVector,
                tint = colors.blue.copy(alpha = 0.85f),
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        IOSText(
            text = title,
            style = type.headline.copy(textAlign = TextAlign.Center),
            color = colors.label
        )
        Spacer(Modifier.height(6.dp))
        IOSText(
            text = message,
            style = type.footnote.copy(textAlign = TextAlign.Center),
            color = colors.secondaryLabel
        )
    }
}

/**
 * iOS-style alert: 270 pt card, 28 pt corners, centered text, hairline-separated
 * buttons. Built with Compose Dialog so it follows the same HIG hierarchy as iOS.
 */
@Composable
fun IOSAlertDialog(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 34.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 310.dp)
                    .shadow(
                        elevation = 24.dp,
                        shape = AlertShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.18f)
                    )
                    .clip(AlertShape)
                    .background(colors.alertBackground)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 19.dp, bottom = 17.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IOSText(
                        text = title,
                        style = type.headline.copy(textAlign = TextAlign.Center),
                        color = colors.label,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    IOSText(
                        text = message,
                        style = type.footnote.copy(textAlign = TextAlign.Center),
                        color = colors.secondaryLabel,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
                Row(modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    AlertActionButton(
                        text = dismissText,
                        onClick = onDismiss,
                        bold = false,
                        color = colors.blue,
                        modifier = Modifier.weight(1f)
                    )
                    Box(modifier = Modifier.width(0.5.dp).height(50.dp).background(colors.separator))
                    AlertActionButton(
                        text = confirmText,
                        onClick = onConfirm,
                        bold = true,
                        color = if (destructive) colors.red else colors.blue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertActionButton(
    text: String,
    onClick: () -> Unit,
    bold: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .height(44.dp)
            .background(if (pressed) colors.fill else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        IOSText(
            text = text,
            style = LinkSaverDesign.type.body.copy(
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = color,
            maxLines = 1
        )
    }
}
