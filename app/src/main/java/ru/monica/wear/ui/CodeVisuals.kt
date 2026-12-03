package ru.monica.wear.ui

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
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
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import ru.monica.wear.R
import ru.monica.wear.model.DialShapePreset
import ru.monica.wear.model.OtpType

// Bundled OFL font (subset with wght=800, opsz=48 baked and live wdth axis 75..100).
@OptIn(ExperimentalTextApi::class)
private fun flexFont(width: Float) = FontFamily(Font(
    R.font.roboto_flex, weight = FontWeight.ExtraBold,
    variationSettings = FontVariation.Settings(FontVariation.width(width))
))
internal val expressiveFont = flexFont(95f)
private val narrowCodeFont = flexFont(75f)

// Closed 6-transition cycle (5s per morph on a 30s TOTP) starting & ending on 6-fold symmetric
// Cookie6Sided so wrapping 0s (0 deg) -> period (-180 deg) is visually seamless with zero rewind.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal val CountdownMorphPolygons = listOf(
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Sunny,
    MaterialShapes.Oval,
    MaterialShapes.Cookie4Sided,
    MaterialShapes.SoftBurst,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Cookie6Sided,
)

internal fun countdownProgressStart(remaining: Int, period: Int): Float {
    val safePeriod = period.coerceAtLeast(1)
    return (remaining.coerceIn(0, safePeriod).toFloat() / safePeriod).coerceIn(0f, 1f)
}

internal fun countdownProgressEnd(remaining: Int, period: Int): Float {
    val safePeriod = period.coerceAtLeast(1)
    val next = (remaining - 1).coerceIn(0, safePeriod)
    return (next.toFloat() / safePeriod).coerceIn(0f, 1f)
}

internal fun shouldSnapCountdownProgress(current: Float, target: Float, period: Int): Boolean {
    val step = 1f / period.coerceAtLeast(1)
    return current < target - step * 0.5f || current > target + step * 1.5f
}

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
    modifier: Modifier = Modifier,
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
    BoxWithConstraints(modifier.fillMaxWidth()) {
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
 * determinate ContainedLoadingIndicator / LoadingIndicator + MaterialShapes polygon sequence,
 * so every morph step and clockwise rotation stays strictly synchronized with the countdown.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpressiveMorphBadge(
    size: Dp,
    containerColor: Color,
    progress: () -> Float,
    haloColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val hasHalo = haloColor.alpha > 0f

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (hasHalo) {
            ContainedLoadingIndicator(
                progress = progress,
                modifier = Modifier.fillMaxSize(),
                containerColor = haloColor,
                indicatorColor = containerColor,
                containerShape = CircleShape,
                polygons = CountdownMorphPolygons,
            )
        } else {
            LoadingIndicator(
                progress = progress,
                modifier = Modifier.fillMaxSize(),
                color = containerColor,
                polygons = CountdownMorphPolygons,
            )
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
    isSteam: Boolean = false,
    haloColor: Color = Color.Transparent,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val safePeriod = period.coerceAtLeast(1)
    val target = countdownProgressStart(remaining, safePeriod)
    val nextTarget = countdownProgressEnd(remaining, safePeriod)
    val animEnabled = animate && ValueAnimator.areAnimatorsEnabled()
    val animatedProgress = remember { Animatable(target) }
    LaunchedEffect(remaining, safePeriod, animEnabled) {
        if (!animEnabled || remaining <= 0) {
            animatedProgress.snapTo(target)
            return@LaunchedEffect
        }
        val step = 1f / safePeriod
        if (shouldSnapCountdownProgress(animatedProgress.value, target, safePeriod)) {
            animatedProgress.snapTo(target)
        }
        val remainingSlice = (animatedProgress.value - nextTarget).coerceAtLeast(0f)
        if (remainingSlice > 0f) {
            val durationMs = ((remainingSlice / step) * 1000f).toInt().coerceIn(50, 1000)
            animatedProgress.animateTo(
                targetValue = nextTarget,
                animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
            )
        }
    }
    val urgent = remaining <= 5 && period >= 10
    val badgeColor by animateColorAsState(
        targetValue = when {
            urgent -> MaterialTheme.colorScheme.error
            isSteam -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(250),
        label = "countdown-bg",
    )
    val digitColor by animateColorAsState(
        targetValue = when {
            urgent -> MaterialTheme.colorScheme.onError
            isSteam -> MaterialTheme.colorScheme.onTertiary
            else -> MaterialTheme.colorScheme.onPrimary
        },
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
        progress = { animatedProgress.value },
        haloColor = haloColor,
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
 * Curated radially-symmetric Material 3 Expressive dial shapes that rotate smoothly without wobble.
 * Asymmetric shapes (Arch, Slanted, Arrow, Pill, etc.) are intentionally excluded.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun dialShapePolygon(preset: DialShapePreset) = when (preset) {
    DialShapePreset.Sunny -> MaterialShapes.Sunny
    DialShapePreset.VerySunny -> MaterialShapes.VerySunny
    DialShapePreset.SoftBurst -> MaterialShapes.SoftBurst
    DialShapePreset.Cookie12Sided -> MaterialShapes.Cookie12Sided
    DialShapePreset.Cookie9Sided -> MaterialShapes.Cookie9Sided
    DialShapePreset.Cookie7Sided -> MaterialShapes.Cookie7Sided
    DialShapePreset.Flower -> MaterialShapes.Flower
    DialShapePreset.Clover8Leaf -> MaterialShapes.Clover8Leaf
}

internal fun dialShapeLabel(preset: DialShapePreset): String = when (preset) {
    DialShapePreset.Sunny -> words("柔和太阳", "Soft sun")
    DialShapePreset.VerySunny -> words("灿烂太阳", "Radiant sun")
    DialShapePreset.SoftBurst -> words("星芒十角", "Soft burst")
    DialShapePreset.Cookie12Sided -> words("十二瓣曲奇", "12-petal cookie")
    DialShapePreset.Cookie9Sided -> words("九瓣曲奇", "9-petal cookie")
    DialShapePreset.Cookie7Sided -> words("七瓣曲奇", "7-petal cookie")
    DialShapePreset.Flower -> words("八瓣花朵", "Flower")
    DialShapePreset.Clover8Leaf -> words("八叶幸运草", "8-leaf clover")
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
    nextCode: String? = null,
    type: OtpType = OtpType.TOTP,
    isSteam: Boolean = false,
    hidden: Boolean = false,
    errorNote: String? = null,
    animate: Boolean = true,
    dialShape: DialShapePreset = DialShapePreset.Sunny,
    countdownVibration: Boolean = true,
    onDialClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var lastVibratedSecond by remember(issuer, account) { mutableIntStateOf(-1) }
    val expiringTick = animate &&
        resumed &&
        countdownVibration &&
        code != "—" &&
        type != OtpType.HOTP &&
        period >= 10 &&
        remaining != null &&
        remaining in 1..5
    LaunchedEffect(remaining, expiringTick) {
        if (expiringTick && remaining != null) {
            if (remaining != lastVibratedSecond) {
                lastVibratedSecond = remaining
                wearCountdownTick(context, view)
            }
        } else if (remaining == null || remaining > 5) {
            lastVibratedSecond = -1
        }
    }

    // Keep screen awake up to 60s while viewing a revealed code so watch auto-dim doesn't cut off mid-read.
    KeepScreenOn(
        enabled = animate && !hidden && code != "—",
        timeoutMs = 60_000L,
        resetKey = "$issuer|$account|$hidden|$code",
    )
    ScreenScaffold(timeText = null, scrollIndicator = null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 10.dp, bottom = 10.dp, start = 8.dp, end = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            CodeHero(
                code = code,
                account = errorNote ?: account,
                remaining = remaining,
                period = period,
                issuer = issuer,
                nextCode = nextCode,
                type = type,
                isSteam = isSteam,
                hidden = hidden,
                fullScreen = true,
                animate = animate,
                dialShape = dialShape,
                onDialClick = onDialClick,
            )
        }
    }
}

internal fun formatDisplayCode(code: String): String = when {
    code.all(Char::isDigit) && code.length == 6 -> code.chunked(3).joinToString(" ")
    code.all(Char::isDigit) && code.length == 8 -> code.chunked(4).joinToString(" ")
    else -> code
}

/**
 * Centerpiece Wear OS M3E rotating dial built exclusively from official Material 3 Expressive shapes:
 * - Rotating customizable radially-symmetric MaterialShapes watch body
 * - Stationary centered Roboto Flex OTP code (blinking in the last 5s) + compact Next code
 * - Top-left MaterialShapes.Pentagon icon badge sitting directly on top of the dial rim (no cutout)
 * - Bottom-right Material 3 1.5.0 LoadingIndicator morphing countdown sitting directly on top (no cutout)
 * - Top prominent title + bottom M3E capsule account/status pill
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CodeHero(
    code: String,
    account: String,
    remaining: Int? = null,
    period: Int = 30,
    issuer: String = "",
    nextCode: String? = null,
    type: OtpType = OtpType.TOTP,
    isSteam: Boolean = false,
    hidden: Boolean = false,
    fullScreen: Boolean = false,
    animate: Boolean = true,
    dialShape: DialShapePreset = DialShapePreset.Sunny,
    onDialClick: (() -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val largeText = density.fontScale > 1.1f

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val availableWidthDp = if (maxWidth.value.isFinite() && maxWidth > 0.dp) maxWidth.value else configuration.screenWidthDp.toFloat()
        val minScreenDp = minOf(availableWidthDp, configuration.screenHeightDp.toFloat())
        val dialScale = when {
            fullScreen && largeText -> 0.56f
            fullScreen -> 0.60f
            largeText -> 0.58f
            else -> 0.63f
        }
        val dialSize = (minScreenDp * dialScale).coerceIn(104f, if (fullScreen) 146f else 138f).dp
        val topBadgeSize = (dialSize.value * 0.29f).coerceIn(30f, 40f).dp
        val bottomBadgeSize = (dialSize.value * 0.34f).coerceIn(36f, 46f).dp
        val stageSize = dialSize + 6.dp
        val badgeInset = (dialSize.value * 0.01f).dp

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
        val iconBadgeBg = if (isSteam) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondaryContainer
        val iconBadgeFg = if (isSteam) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSecondaryContainer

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

        val shouldBlinkCode = urgent && !invalid && !hidden && type != OtpType.HOTP && animEnabled
        val codeBlinkAlpha: Float = if (shouldBlinkCode) {
            val blinkTransition = rememberInfiniteTransition(label = "m3e-expiry-blink")
            val alpha by blinkTransition.animateFloat(
                initialValue = 1f,
                targetValue = 0.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 450, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "code-blink-alpha",
            )
            alpha
        } else {
            1f
        }

        val resolvedDialShape = dialShapePolygon(dialShape).toShape()
        val serviceIcon = remember(issuer, type, isSteam) { otpIconFor(issuer, type, isSteam) }
        val displayTitle = issuer.ifBlank { account }
        val formattedNext = if (!hidden && !invalid && type != OtpType.HOTP && !nextCode.isNullOrBlank()) formatDisplayCode(nextCode) else null
        val bottomText = when {
            account.isNotBlank() && (!fullScreen || account != displayTitle) -> account
            hidden -> words("点表盘显示", "Tap dial to reveal")
            else -> ""
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (fullScreen) 2.dp else 4.dp),
        ) {
            if (fullScreen && displayTitle.isNotBlank()) {
                Text(
                    text = displayTitle,
                    modifier = Modifier
                        .widthIn(max = (minScreenDp * 0.54f).coerceIn(96f, 144f).dp)
                        .testTag("code-title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontSize = if (largeText) 12.sp else 13.sp,
                    lineHeight = if (largeText) 14.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSteam) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            Box(
                modifier = Modifier.size(stageSize),
                contentAlignment = Alignment.Center,
            ) {
                // Rotating official MaterialShapes watch dial body (clean, no progress bar).
                Box(
                    modifier = Modifier
                        .size(dialSize)
                        .testTag("code-dial")
                        .graphicsLayer { rotationZ = dialRotation }
                        .clip(resolvedDialShape)
                        .background(dialContainerColor, resolvedDialShape)
                        .then(
                            if (onDialClick != null && !invalid) {
                                Modifier.clickable(
                                    role = Role.Button,
                                    onClickLabel = if (hidden) words("显示验证码", "Show code") else words("复制当前验证码", "Copy current code"),
                                    onClick = onDialClick,
                                )
                            } else {
                                Modifier
                            }
                        ),
                )

                // Stationary upright OTP verification code + compact Next code inside the rotating dial.
                // Kept outside the clickable dial Box so code-digits stays unmerged in semantics.
                Box(
                    modifier = Modifier.size(dialSize * 0.72f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                    ) {
                        CodeDisplay(
                            code = code,
                            preferredSize = if (largeText) 25.sp else 29.sp,
                            color = dialContentColor,
                            modifier = Modifier.graphicsLayer { alpha = codeBlinkAlpha },
                        )
                        if (formattedNext != null) {
                            Text(
                                text = "Next $formattedNext",
                                modifier = Modifier.testTag("code-next"),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontSize = if (largeText) 9.sp else 10.sp,
                                lineHeight = if (largeText) 10.sp else 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = dialContentColor.copy(alpha = 0.76f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        } else if (type == OtpType.HOTP) {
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

                // Top-left official M3E Pentagon badge sitting cleanly on top of the dial rim (no black cutout).
                ExpressiveIconBadge(
                    icon = serviceIcon,
                    size = topBadgeSize,
                    iconSize = (topBadgeSize.value * 0.48f).dp,
                    containerColor = iconBadgeBg,
                    iconTint = iconBadgeFg,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = badgeInset, y = badgeInset)
                        .testTag("code-icon-badge"),
                )

                // Bottom-right official Material 3 1.5.0 LoadingIndicator morphing countdown sitting cleanly on top (no cutout).
                if (remaining != null) {
                    MorphCountdown(
                        remaining = remaining,
                        period = period,
                        compact = false,
                        isSteam = isSteam,
                        animate = animate,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = -badgeInset, y = -badgeInset)
                            .size(bottomBadgeSize),
                    )
                }
            }

            // Bottom M3E capsule status/account pill (echoing the reference locked pill).
            if (bottomText.isNotBlank()) {
                val pillShape = MaterialTheme.shapes.small
                Row(
                    modifier = Modifier
                        .widthIn(max = (minScreenDp * 0.62f).coerceIn(112f, 166f).dp)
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
                            bottomText.contains("@") -> Icons.Rounded.AlternateEmail
                            else -> Icons.Rounded.Person
                        },
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = bottomText,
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
