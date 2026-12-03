package ru.monica.wear.ui

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SegmentedCircularProgressIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import ru.monica.wear.R
import ru.monica.wear.model.OtpType

// Bundled OFL font: no network/provider dependency when displaying a token offline.
@OptIn(ExperimentalTextApi::class)
private fun flexFont(width: Float) = FontFamily(Font(
    R.font.roboto_flex, weight = FontWeight.ExtraBold,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(800), FontVariation.width(width), FontVariation.Setting("opsz", 48f)
    )
))
internal val expressiveFont = flexFont(95f)
private val narrowCodeFont = flexFont(75f)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal val CountdownMorphPolygons = listOf(
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.SoftBurst,
    MaterialShapes.Cookie4Sided,
    MaterialShapes.Oval,
)

internal fun otpIconFor(issuer: String, type: OtpType = OtpType.TOTP, isSteam: Boolean = false): ImageVector {
    if (isSteam || type == OtpType.STEAM) return Icons.Rounded.SportsEsports
    if (type == OtpType.HOTP) return Icons.Rounded.Dialpad
    if (type == OtpType.MOTP || type == OtpType.YANDEX) return Icons.Rounded.Pin
    val key = issuer.lowercase()
    return when {
        key.contains("steam") || key.contains("game") || key.contains("epic") || key.contains("nintendo") -> Icons.Rounded.SportsEsports
        key.contains("github") || key.contains("gitlab") || key.contains("bitbucket") || key.contains("git") || key.contains("code") -> Icons.Rounded.Code
        key.contains("mail") || key.contains("google") || key.contains("proton") || key.contains("outlook") || key.contains("icloud") -> Icons.Rounded.AlternateEmail
        key.contains("cloud") || key.contains("aws") || key.contains("azure") || key.contains("docker") || key.contains("vercel") -> Icons.Rounded.Cloud
        key.contains("bank") || key.contains("pay") || key.contains("wallet") || key.contains("coin") || key.contains("binance") || key.contains("stripe") -> Icons.Rounded.AccountBalance
        key.contains("discord") || key.contains("telegram") || key.contains("slack") || key.contains("chat") || key.contains("twitter") -> Icons.Rounded.Forum
        key.contains("microsoft") || key.contains("apple") || key.contains("amazon") || key.contains("meta") -> Icons.Rounded.VerifiedUser
        else -> Icons.Rounded.VpnKey
    }
}

@Composable
fun CodeDisplay(
    code: String,
    preferredSize: TextUnit = 38.sp,
    color: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Only numeric codes are grouped; Steam's alphabet and hidden codes keep their shape.
    val display = when {
        code.all(Char::isDigit) && code.length == 6 -> code.chunked(3).joinToString(" ")
        code.all(Char::isDigit) && code.length == 8 -> code.chunked(4).joinToString(" ")
        else -> code
    }
    val style = TextStyle(
        fontFamily = if (code.length > 8) narrowCodeFont else expressiveFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = preferredSize,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.sp,
        textAlign = TextAlign.Center,
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val natural = measurer.measure(display, style, softWrap = false, maxLines = 1)
        val available = (with(density) { maxWidth.toPx() } - 6f).coerceAtLeast(1f)
        var fitted = preferredSize * (available / natural.size.width.coerceAtLeast(1)).coerceIn(0.1f, 1f)
        repeat(6) {
            val checked = measurer.measure(display, style.copy(fontSize = fitted), softWrap = false, maxLines = 1)
            if (checked.size.width > available && fitted.value > 8f) {
                fitted *= (available / checked.size.width.coerceAtLeast(1)).coerceIn(0.5f, 0.96f)
            }
        }
        Text(
            display,
            Modifier.fillMaxWidth().testTag("code-digits"),
            style = style.copy(fontSize = fitted, lineHeight = fitted * 1.08f),
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Official Material 3 Expressive morphing badge powered directly by Material 3 1.5.0
 * ContainedLoadingIndicator / LoadingIndicator + MaterialShapes polygon sequence.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpressiveMorphBadge(
    size: Dp,
    containerColor: Color,
    progress: Float = 0f,
    haloColor: Color = Color.Transparent,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val animEnabled = animate && ValueAnimator.areAnimatorsEnabled()
    val hasHalo = haloColor.alpha > 0f

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (hasHalo) {
            if (animEnabled) {
                ContainedLoadingIndicator(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = haloColor,
                    indicatorColor = containerColor,
                    containerShape = CircleShape,
                    polygons = CountdownMorphPolygons,
                )
            } else {
                ContainedLoadingIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    containerColor = haloColor,
                    indicatorColor = containerColor,
                    containerShape = CircleShape,
                    polygons = CountdownMorphPolygons,
                )
            }
        } else {
            if (animEnabled) {
                LoadingIndicator(
                    modifier = Modifier.fillMaxSize(),
                    color = containerColor,
                    polygons = CountdownMorphPolygons,
                )
            } else {
                LoadingIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    color = containerColor,
                    polygons = CountdownMorphPolygons,
                )
            }
        }
        content()
    }
}

/**
 * Official M3E Pentagon icon badge using MaterialShapes.Pentagon.toShape() + Wear M3 Icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpressiveIconBadge(
    icon: ImageVector,
    size: Dp,
    iconSize: Dp,
    containerColor: Color,
    iconTint: Color,
    haloColor: Color = Color.Transparent,
    haloWidth: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialShapes.Pentagon.toShape()
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (haloColor.alpha > 0f && haloWidth > 0.dp) {
                    Modifier.background(haloColor, CircleShape).padding(haloWidth)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(containerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = iconTint)
    }
}

/**
 * Official Material 3 Expressive morphing countdown badge with exact OTP lifetime semantics.
 * Renders the remaining seconds inside Material 3 1.5.0 ContainedLoadingIndicator / LoadingIndicator.
 */
@Composable
fun MorphCountdown(
    remaining: Int,
    period: Int,
    compact: Boolean = false,
    haloColor: Color = Color.Transparent,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val target = (remaining.toFloat() / period.coerceAtLeast(1)).coerceIn(0f, 1f)
    val urgent = remaining <= 5 && period >= 10
    val badgeColor by animateColorAsState(
        targetValue = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        animationSpec = tween(250),
        label = "countdown-bg",
    )
    val digitColor by animateColorAsState(
        targetValue = if (urgent) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
        animationSpec = tween(250),
        label = "countdown-fg",
    )
    val description = words("${remaining} 秒后更新", "Updates in ${remaining}s")
    val badgeSize = if (compact) 28.dp else 44.dp
    val labelText = remaining.toString()
    val digitSize = when {
        compact && remaining >= 100 -> 8.sp
        compact -> 10.sp
        remaining >= 1000 -> 9.sp
        remaining >= 100 -> 11.sp
        else -> 13.sp
    }

    ExpressiveMorphBadge(
        size = badgeSize,
        containerColor = badgeColor,
        progress = 1f - target,
        haloColor = haloColor,
        animate = animate,
        modifier = modifier
            .testTag("code-countdown")
            .clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
            },
    ) {
        Text(
            text = labelText,
            fontFamily = expressiveFont,
            fontWeight = FontWeight.ExtraBold,
            fontSize = digitSize,
            lineHeight = digitSize,
            color = digitColor,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * Dedicated full-screen Wear OS M3E dial page showing ONLY the rotating scalloped watch dial,
 * satellite icon/countdown shapes, and bottom account/status capsule pill.
 * Tools and actions live on the adjacent horizontal pager page (swipe left/right).
 */
@Composable
fun CodeDialPage(
    code: String,
    account: String,
    remaining: Int? = null,
    period: Int = 30,
    issuer: String = "",
    type: OtpType = OtpType.TOTP,
    isSteam: Boolean = false,
    hidden: Boolean = false,
    errorNote: String? = null,
    animate: Boolean = true,
    onDialClick: (() -> Unit)? = null,
) {
    ScreenScaffold(timeText = null, scrollIndicator = null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 20.dp, bottom = 14.dp, start = 8.dp, end = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            CodeHero(
                code = code,
                account = errorNote ?: account,
                remaining = remaining,
                period = period,
                issuer = issuer,
                type = type,
                isSteam = isSteam,
                hidden = hidden,
                fullScreen = true,
                animate = animate,
                onDialClick = onDialClick,
            )
        }
    }
}

/**
 * Centerpiece Wear OS M3E rotating scalloped dial built exclusively from official M3E components:
 * - Rotating MaterialShapes.Cookie12Sided watch body
 * - Official Wear M3E SegmentedCircularProgressIndicator (12 segments matching the 12 scallops)
 * - Stationary centered Roboto Flex OTP code
 * - Top-left MaterialShapes.Pentagon icon satellite
 * - Bottom-right Material 3 1.5.0 ContainedLoadingIndicator morphing countdown satellite
 * - Bottom M3E capsule status/account pill
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CodeHero(
    code: String,
    account: String,
    remaining: Int? = null,
    period: Int = 30,
    issuer: String = "",
    type: OtpType = OtpType.TOTP,
    isSteam: Boolean = false,
    hidden: Boolean = false,
    fullScreen: Boolean = false,
    animate: Boolean = true,
    onDialClick: (() -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val largeText = density.fontScale > 1.1f

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val availableWidthDp = if (maxWidth.value.isFinite() && maxWidth > 0.dp) maxWidth.value else configuration.screenWidthDp.toFloat()
        val minScreenDp = minOf(availableWidthDp, configuration.screenHeightDp.toFloat())
        val dialScale = when {
            fullScreen && largeText -> 0.59f
            fullScreen -> 0.65f
            largeText -> 0.58f
            else -> 0.63f
        }
        val dialSize = (minScreenDp * dialScale).coerceIn(104f, if (fullScreen) 148f else 138f).dp
        val topBadgeSize = (dialSize.value * 0.31f).coerceIn(32f, 44f).dp
        val bottomBadgeSize = (dialSize.value * 0.35f).coerceIn(38f, 48f).dp
        val stageSize = dialSize + 8.dp
        val badgeInset = (dialSize.value * 0.02f).dp

        val urgent = remaining != null && remaining <= 5 && period >= 10
        val invalid = code == "—"
        val dialContainerColor by animateColorAsState(
            targetValue = when {
                invalid -> MaterialTheme.colorScheme.surfaceContainerHigh
                urgent -> MaterialTheme.colorScheme.errorContainer
                isSteam -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            },
            animationSpec = tween(280),
            label = "dial-container",
        )
        val dialContentColor by animateColorAsState(
            targetValue = when {
                invalid -> MaterialTheme.colorScheme.error
                urgent -> MaterialTheme.colorScheme.onErrorContainer
                isSteam -> MaterialTheme.colorScheme.onTertiaryContainer
                else -> MaterialTheme.colorScheme.onPrimaryContainer
            },
            animationSpec = tween(280),
            label = "dial-content",
        )
        val ringActiveColor by animateColorAsState(
            targetValue = when {
                urgent -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                isSteam -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.80f)
            },
            animationSpec = tween(250),
            label = "ring-active",
        )
        val ringTrackColor = dialContentColor.copy(alpha = 0.14f)
        val surfaceBg = MaterialTheme.colorScheme.background
        val iconBadgeBg = MaterialTheme.colorScheme.secondaryContainer
        val iconBadgeFg = if (isSteam) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSecondaryContainer

        val animEnabled = animate && ValueAnimator.areAnimatorsEnabled()
        val dialRotation: Float = if (animEnabled && !invalid) {
            val transition = rememberInfiniteTransition(label = "m3e-dial-spin")
            val angle by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = (period.coerceIn(10, 60)) * 1000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "dial-angle",
            )
            angle
        } else {
            0f
        }

        val dialShape = MaterialShapes.Cookie12Sided.toShape()
        val fraction = if (remaining != null) (remaining.toFloat() / period.coerceAtLeast(1)).coerceIn(0f, 1f) else 1f
        val serviceIcon = remember(issuer, type, isSteam) { otpIconFor(issuer, type, isSteam) }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier.size(stageSize),
                contentAlignment = Alignment.Center,
            ) {
                // Rotating scalloped M3E watch dial body + official Wear M3E SegmentedCircularProgressIndicator.
                Box(
                    modifier = Modifier
                        .size(dialSize)
                        .testTag("code-dial")
                        .graphicsLayer { rotationZ = dialRotation }
                        .clip(dialShape)
                        .background(dialContainerColor, dialShape)
                        .then(
                            if (onDialClick != null && !invalid) {
                                Modifier.clickable(
                                    role = Role.Button,
                                    onClickLabel = words("复制当前验证码", "Copy current code"),
                                    onClick = onDialClick,
                                )
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!invalid) {
                        SegmentedCircularProgressIndicator(
                            segmentCount = 12,
                            progress = { if (remaining != null) fraction else 1f },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                                .clearAndSetSemantics {},
                            strokeWidth = 3.dp,
                            colors = ProgressIndicatorDefaults.colors(
                                indicatorColor = ringActiveColor,
                                trackColor = ringTrackColor,
                            ),
                        )
                    }
                }

                // Stationary upright OTP verification code inside the rotating dial.
                // Kept outside the clickable dial Box so code-digits stays unmerged in semantics.
                Box(
                    modifier = Modifier.size(dialSize * 0.66f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                    ) {
                        if (issuer.isNotBlank() && !largeText) {
                            Text(
                                text = issuer,
                                modifier = Modifier.widthIn(max = dialSize * 0.46f),
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = dialContentColor.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                        CodeDisplay(
                            code = code,
                            preferredSize = if (largeText) 24.sp else 27.sp,
                            color = dialContentColor,
                        )
                        if (type == OtpType.HOTP) {
                            Text(
                                text = "HOTP",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 8.sp,
                                lineHeight = 9.sp,
                                color = dialContentColor.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Top-left small M3E Pentagon satellite shape hugging the dial rim.
                ExpressiveIconBadge(
                    icon = serviceIcon,
                    size = topBadgeSize,
                    iconSize = (topBadgeSize.value * 0.44f).dp,
                    containerColor = iconBadgeBg,
                    iconTint = iconBadgeFg,
                    haloColor = surfaceBg,
                    haloWidth = 2.5.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = badgeInset, y = badgeInset)
                        .testTag("code-icon-badge"),
                )

                // Bottom-right official Material 3 1.5.0 ContainedLoadingIndicator morphing countdown satellite.
                if (remaining != null) {
                    MorphCountdown(
                        remaining = remaining,
                        period = period,
                        compact = false,
                        haloColor = surfaceBg,
                        animate = animate,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = -badgeInset, y = -badgeInset)
                            .size(bottomBadgeSize),
                    )
                }
            }

            // Bottom M3E capsule status/account pill (echoing the reference locked pill).
            if (account.isNotBlank()) {
                val pillShape = MaterialTheme.shapes.small
                Row(
                    modifier = Modifier
                        .widthIn(max = (minScreenDp * 0.74f).coerceIn(124f, 174f).dp)
                        .clip(pillShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, pillShape)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            pillShape,
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = when {
                            hidden -> Icons.Rounded.VisibilityOff
                            isSteam -> Icons.Rounded.VerifiedUser
                            account.contains("@") -> Icons.Rounded.AlternateEmail
                            else -> Icons.Rounded.Person
                        },
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = account,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * Official Wear Compose M3E Card for the Codes list with SurfaceTransformation,
 * Pentagon service icon badge, and official M3E LoadingIndicator compact countdown.
 */
@Composable
fun CodeTile(
    title: String,
    account: String,
    code: String?,
    remaining: Int?,
    period: Int,
    type: OtpType = OtpType.TOTP,
    favorite: Boolean = false,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
    open: () -> Unit,
) {
    val serviceIcon = remember(title, type) { otpIconFor(title, type, isSteam = type == OtpType.STEAM) }
    val borderColor = if (favorite) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    Card(
        onClick = open,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
        transformation = transformation,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            ExpressiveIconBadge(
                icon = serviceIcon,
                size = 22.dp,
                iconSize = 12.dp,
                containerColor = if (type == OtpType.STEAM) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                iconTint = if (type == OtpType.STEAM) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (favorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (remaining != null) {
                MorphCountdown(remaining = remaining, period = period, compact = true, animate = animate)
            }
        }
        Spacer(Modifier.height(3.dp))
        if (code != null) {
            CodeDisplay(
                code = code,
                preferredSize = 30.sp,
                color = if (type == OtpType.STEAM) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            )
        } else {
            Text(
                text = words("参数无效", "Invalid parameters"),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (account.isNotBlank() && account != title) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = account,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
