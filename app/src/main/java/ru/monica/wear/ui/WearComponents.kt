package ru.monica.wear.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.foundation.lazy.*
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.*

fun words(zh: String, en: String): String = if (java.util.Locale.getDefault().language == "zh") zh else en

internal val LocalWearTransformationSpec = staticCompositionLocalOf<TransformationSpec?> { null }
internal val LocalSwipeToDismissBoxState = staticCompositionLocalOf<SwipeToDismissBoxState?> { null }
internal val LocalAllowScreenshots = staticCompositionLocalOf { true }

internal fun wearHaptic(view: android.view.View, confirm: Boolean = false) {
    val flag = if (confirm) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.CLOCK_TICK
    runCatching { view.performHapticFeedback(flag) }
}

/** Matches Monica Android HapticFeedbackHelper.performCountdownTick() (VibrationPatterns.TICK). */
private val COUNTDOWN_TICK_PATTERN = longArrayOf(0L, 50L, 40L, 50L)

internal fun wearCountdownTick(context: android.content.Context, view: android.view.View) {
    val vibrated = runCatching {
        val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.os.Vibrator::class.java)
        }
        if (vibrator?.hasVibrator() == true) {
            vibrator.vibrate(android.os.VibrationEffect.createWaveform(COUNTDOWN_TICK_PATTERN, -1))
            true
        } else {
            false
        }
    }.getOrDefault(false)
    if (!vibrated) {
        runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
    }
}

@Composable
internal fun KeepScreenOn(enabled: Boolean = true, timeoutMs: Long = 0L, resetKey: Any? = Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    var active by remember(enabled, timeoutMs, resetKey) { mutableStateOf(enabled) }
    LaunchedEffect(enabled, timeoutMs, resetKey) {
        active = enabled
        if (enabled && timeoutMs > 0L) {
            kotlinx.coroutines.delay(timeoutMs)
            active = false
        }
    }
    DisposableEffect(view, active) {
        if (!active) return@DisposableEffect onDispose {}
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
}

enum class WearActionTone {
    Default,
    Tertiary,
    Error,
}

/**
 * Reusable official Material 3 Expressive polygon icon badge backed by
 * androidx.compose.material3.MaterialShapes + androidx.graphics.shapes.RoundedPolygon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveShapeBadge(
    icon: ImageVector,
    polygon: RoundedPolygon = MaterialShapes.Cookie6Sided,
    size: Dp = 28.dp,
    iconSize: Dp = 15.dp,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    haloColor: Color = Color.Transparent,
    haloWidth: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val shape = polygon.toShape()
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
 * Official Wear Compose 1.7.2 M3E HorizontalPagerScaffold with curved HorizontalPageIndicator,
 * AnimatedPage circular-bezel scaling, spring snap physics, and SwipeDismissableNavHost edge
 * handoff on page 0. Rotary input stays dedicated to vertical lists inside each page.
 */
@Composable
fun WearHorizontalPager(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    enableEdgeDismiss: Boolean = true,
    homePage: Int = 0,
    pageContent: @Composable (page: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val swipeState = LocalSwipeToDismissBoxState.current
    BackHandler(pagerState.currentPage != homePage) {
        scope.launch { pagerState.animateScrollToPage(homePage) }
    }
    HorizontalPagerScaffold(
        pagerState = pagerState,
        modifier = modifier.fillMaxSize().testTag("wear-pager"),
        pageIndicator = {
            HorizontalPageIndicator(pagerState = pagerState)
        },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (enableEdgeDismiss && swipeState != null && pagerState.currentPage == 0) {
                        Modifier.edgeSwipeToDismiss(swipeState)
                    } else {
                        Modifier
                    }
                ),
            flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(state = pagerState),
            rotaryScrollableBehavior = null,
        ) { page ->
            AnimatedPage(pageIndex = page, pagerState = pagerState) {
                pageContent(page)
            }
        }
    }
}

/**
 * Official Wear Compose 1.7.2 M3E VerticalPagerScaffold with curved VerticalPageIndicator,
 * AnimatedPage circular-bezel scaling, and spring snap physics for vertical code switching.
 */
@Composable
fun WearVerticalPager(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    showIndicator: Boolean = true,
    key: ((page: Int) -> Any)? = null,
    pageContent: @Composable (page: Int) -> Unit,
) {
    VerticalPagerScaffold(
        pagerState = pagerState,
        modifier = modifier.fillMaxSize().testTag("wear-vertical-pager"),
        pageIndicator = {
            if (showIndicator && pagerState.pageCount > 1) {
                VerticalPageIndicator(pagerState = pagerState)
            }
        },
    ) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(state = pagerState),
            key = key,
        ) { page ->
            AnimatedPage(pageIndex = page, pagerState = pagerState) {
                pageContent(page)
            }
        }
    }
}

internal data class WearPageInsets(
    val horizontalDp: Float,
    val topDp: Float,
    val bottomDp: Float,
)

/**
 * Responsive round-watch buffer insets for WearPage lists so scrolling all the way to the top
 * or bottom keeps the topmost header/item and bottommost action completely clear of TimeText,
 * bottom page indicators, and the narrow circular screen arcs.
 */
internal fun wearPageInsetsFor(
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    compactHeader: Boolean,
    hasEdgeButton: Boolean,
): WearPageInsets {
    val safeWidth = viewportWidthDp.coerceAtLeast(160f)
    val safeHeight = viewportHeightDp.coerceAtLeast(160f)
    val horizontal = (safeWidth * 0.052f).coerceIn(10f, 12.5f)
    val top = if (compactHeader) {
        (safeHeight * 0.23f).coerceIn(44f, 56f)
    } else {
        (safeHeight * 0.18f).coerceIn(36f, 46f)
    }
    val bottom = if (hasEdgeButton) {
        (safeHeight * 0.32f).coerceIn(66f, 82f)
    } else {
        (safeHeight * 0.28f).coerceIn(56f, 72f)
    }
    return WearPageInsets(horizontalDp = horizontal, topDp = top, bottomDp = bottom)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WearPage(
    title: String,
    compactHeader: Boolean = false,
    initialAnchorItemIndex: Int = 0,
    headerIcon: ImageVector? = null,
    headerShape: RoundedPolygon = MaterialShapes.Cookie9Sided,
    headerTone: WearActionTone = WearActionTone.Default,
    edgeButton: (@Composable BoxScope.() -> Unit)? = null,
    content: TransformingLazyColumnScope.() -> Unit,
) {
    val state = rememberTransformingLazyColumnState(initialAnchorItemIndex = initialAnchorItemIndex)
    val transformationSpec = rememberTransformationSpec()
    val configuration = LocalConfiguration.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportWidth = if (maxWidth.value.isFinite() && maxWidth > 0.dp) maxWidth.value else configuration.screenWidthDp.toFloat()
        val viewportHeight = if (maxHeight.value.isFinite() && maxHeight > 0.dp) maxHeight.value else configuration.screenHeightDp.toFloat()
        val insets = wearPageInsetsFor(
            viewportWidthDp = viewportWidth,
            viewportHeightDp = viewportHeight,
            compactHeader = compactHeader,
            hasEdgeButton = edgeButton != null,
        )
        val basePadding = PaddingValues(
            start = insets.horizontalDp.dp,
            end = insets.horizontalDp.dp,
            top = insets.topDp.dp,
            bottom = insets.bottomDp.dp,
        )

        CompositionLocalProvider(LocalWearTransformationSpec provides transformationSpec) {
            if (edgeButton != null) {
                ScreenScaffold(
                    scrollState = state,
                    contentPadding = basePadding,
                    edgeButton = edgeButton,
                ) { padding ->
                    WearTransformingList(state, padding, title, compactHeader, headerIcon, headerShape, headerTone, transformationSpec, content)
                }
            } else {
                ScreenScaffold(
                    scrollState = state,
                    contentPadding = basePadding,
                ) { padding ->
                    WearTransformingList(state, padding, title, compactHeader, headerIcon, headerShape, headerTone, transformationSpec, content)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WearTransformingList(
    state: TransformingLazyColumnState,
    padding: PaddingValues,
    title: String,
    compactHeader: Boolean,
    headerIcon: ImageVector?,
    headerShape: RoundedPolygon,
    headerTone: WearActionTone,
    transformationSpec: TransformationSpec,
    content: TransformingLazyColumnScope.() -> Unit,
) {
    TransformingLazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!compactHeader) {
            item(key = "__wear_header__") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 6.dp, start = 14.dp, end = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        if (headerIcon != null) {
                            val badgeBg = when (headerTone) {
                                WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer
                                WearActionTone.Error -> MaterialTheme.colorScheme.errorContainer
                                WearActionTone.Default -> MaterialTheme.colorScheme.primaryContainer
                            }
                            val badgeFg = when (headerTone) {
                                WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiary
                                WearActionTone.Error -> MaterialTheme.colorScheme.error
                                WearActionTone.Default -> MaterialTheme.colorScheme.primary
                            }
                            ExpressiveShapeBadge(
                                icon = headerIcon,
                                polygon = headerShape,
                                size = 24.dp,
                                iconSize = 13.dp,
                                containerColor = badgeBg,
                                iconTint = badgeFg,
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = when (headerTone) {
                                WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiary
                                WearActionTone.Error -> MaterialTheme.colorScheme.error
                                WearActionTone.Default -> MaterialTheme.colorScheme.primary
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        content()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WearAction(
    title: String,
    subtitle: String = "",
    enabled: Boolean = true,
    primary: Boolean = false,
    subtitleLines: Int = 3,
    icon: ImageVector? = null,
    iconShape: RoundedPolygon = MaterialShapes.Cookie6Sided,
    tone: WearActionTone = WearActionTone.Default,
    transformation: SurfaceTransformation? = null,
    onClick: () -> Unit,
) {
    val effectiveShape = if (tone == WearActionTone.Error) MaterialShapes.SoftBurst else iconShape
    val iconSlot: (@Composable BoxScope.() -> Unit)? = icon?.let { vector ->
        {
            val badgeBg = when {
                primary -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)
                tone == WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer
                tone == WearActionTone.Error -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            }
            val badgeFg = when {
                primary -> MaterialTheme.colorScheme.onPrimary
                tone == WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiary
                tone == WearActionTone.Error -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            }
            ExpressiveShapeBadge(
                icon = vector,
                polygon = effectiveShape,
                size = 28.dp,
                iconSize = 15.dp,
                containerColor = badgeBg,
                iconTint = badgeFg,
            )
        }
    }
    val secondarySlot: (@Composable RowScope.() -> Unit)? = if (subtitle.isBlank()) null else {
        { Text(subtitle, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis) }
    }
    if (primary) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = enabled,
            colors = when (tone) {
                WearActionTone.Tertiary -> ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                    secondaryContentColor = MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.8f),
                )
                WearActionTone.Error -> ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    secondaryContentColor = MaterialTheme.colorScheme.onError.copy(alpha = 0.8f),
                )
                WearActionTone.Default -> ButtonDefaults.buttonColors()
            },
            transformation = transformation,
            icon = iconSlot,
            secondaryLabel = secondarySlot,
            label = { Text(title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        )
    } else {
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = enabled,
            colors = when (tone) {
                WearActionTone.Tertiary -> ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    secondaryContentColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.78f),
                )
                WearActionTone.Error -> ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    contentColor = MaterialTheme.colorScheme.error,
                    secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.82f),
                )
                WearActionTone.Default -> ButtonDefaults.filledTonalButtonColors()
            },
            transformation = transformation,
            icon = iconSlot,
            secondaryLabel = secondarySlot,
            label = { Text(title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        )
    }
}

/**
 * Expressive Material 3 Search Bar pill tuned for round Wear OS displays.
 * Distinct CircleShape container with Cookie6Sided search badge, active query highlight,
 * and an inline animated clear IconButton when a query is active.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WearSearchBar(
    label: String,
    query: String,
    tone: WearActionTone = WearActionTone.Default,
    onClear: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val active = query.isNotBlank()
    val accent = if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val accentContainer = if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
    val containerColor = if (active) accentContainer.copy(alpha = 0.52f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val borderColor = if (active) accent.copy(alpha = 0.72f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val badgeBg = if (active) accent else accentContainer.copy(alpha = 0.9f)
    val badgeFg = if (active) {
        if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary
    } else {
        accent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .border(BorderStroke(if (active) 1.5.dp else 1.dp, borderColor), CircleShape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = if (active && onClear != null) 6.dp else 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExpressiveShapeBadge(
            icon = Icons.Rounded.Search,
            polygon = MaterialShapes.Cookie6Sided,
            size = 30.dp,
            iconSize = 16.dp,
            containerColor = badgeBg,
            iconTint = badgeFg,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            if (active) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = query,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (active && onClear != null) {
            FilledTonalIconButton(
                onClick = onClear,
                modifier = Modifier.size(32.dp),
                shapes = IconButtonDefaults.animatedShapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = words("清除搜索", "Clear search"),
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }
    }
}

/**
 * Expressive Material 3 form field row visually distinct from capsule action buttons:
 * large 22.dp rounded-rect recessed field surface, outline border that brightens when filled
 * or highlights on error, official MaterialShapes leading icon badge, stacked label + value,
 * and compact trailing edit/picker indicator.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WearFormField(
    label: String,
    value: String,
    placeholder: String = words("轻点输入…", "Tap to enter…"),
    icon: ImageVector = Icons.Rounded.Edit,
    iconShape: RoundedPolygon = MaterialShapes.Pentagon,
    tone: WearActionTone = WearActionTone.Default,
    isError: Boolean = false,
    secret: Boolean = false,
    picker: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val hasValue = value.isNotBlank()
    val fieldShape = RoundedCornerShape(22.dp)
    val accent = when {
        isError -> MaterialTheme.colorScheme.error
        tone == WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val accentContainer = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        tone == WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val containerColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.24f)
        hasValue -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.78f)
        hasValue -> accent.copy(alpha = 0.48f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(fieldShape)
            .background(containerColor, fieldShape)
            .border(BorderStroke(if (isError) 1.5.dp else 1.dp, borderColor), fieldShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExpressiveShapeBadge(
            icon = icon,
            polygon = if (isError) MaterialShapes.SoftBurst else iconShape,
            size = 28.dp,
            iconSize = 15.dp,
            containerColor = accentContainer.copy(alpha = if (hasValue || isError) 0.92f else 0.7f),
            iconTint = accent,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (hasValue || isError) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (hasValue) value else placeholder,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (hasValue) FontWeight.Medium else FontWeight.Normal,
                color = when {
                    isError -> MaterialTheme.colorScheme.error
                    hasValue -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.66f)
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    if (hasValue || isError) accentContainer.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when {
                    picker -> Icons.Rounded.UnfoldMore
                    secret -> Icons.Rounded.Password
                    else -> Icons.Rounded.Edit
                },
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = if (hasValue || isError) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun WearPillNote(text: String, icon: ImageVector? = null) {
    val shape = MaterialTheme.shapes.small
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer, shape)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)), shape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.secondary)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Expressive M3E status/info card with an official MaterialShapes icon badge
 * so important guidance, sync status, and warnings stand out clearly without walls of raw text.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WearInfoCard(
    text: String,
    icon: ImageVector = Icons.Rounded.Info,
    polygon: RoundedPolygon = MaterialShapes.Cookie6Sided,
    tone: WearActionTone = WearActionTone.Default,
) {
    val shape = MaterialTheme.shapes.medium
    val container = when (tone) {
        WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        WearActionTone.Error -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        WearActionTone.Default -> MaterialTheme.colorScheme.surfaceContainer
    }
    val border = when (tone) {
        WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
        WearActionTone.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
        WearActionTone.Default -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    }
    val badgeBg = when (tone) {
        WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer
        WearActionTone.Error -> MaterialTheme.colorScheme.errorContainer
        WearActionTone.Default -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeFg = when (tone) {
        WearActionTone.Tertiary -> MaterialTheme.colorScheme.tertiary
        WearActionTone.Error -> MaterialTheme.colorScheme.error
        WearActionTone.Default -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container, shape)
            .border(BorderStroke(1.dp, border), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExpressiveShapeBadge(
            icon = icon,
            polygon = polygon,
            size = 28.dp,
            iconSize = 15.dp,
            containerColor = badgeBg,
            iconTint = badgeFg,
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = if (tone == WearActionTone.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun WearNote(text: String, error: Boolean = false) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EmptyMessage(
    title: String,
    detail: String,
    icon: ImageVector = Icons.Rounded.Inbox,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    tone: WearActionTone = WearActionTone.Default,
) {
    val bg = if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val accentBg = if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    val accentFg = if (tone == WearActionTone.Tertiary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onTertiary

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            ExpressiveShapeBadge(
                icon = icon,
                polygon = polygon,
                size = 50.dp,
                iconSize = 24.dp,
                containerColor = bg,
                iconTint = fg,
            )
            ExpressiveShapeBadge(
                icon = Icons.Rounded.AutoAwesome,
                polygon = MaterialShapes.Sunny,
                size = 20.dp,
                iconSize = 10.dp,
                containerColor = accentBg,
                iconTint = accentFg,
                haloColor = MaterialTheme.colorScheme.background,
                haloWidth = 2.dp,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        WearNote(detail)
    }
}

class UiActions(private val scope: CoroutineScope, private val verify: suspend () -> Boolean) {
    var busy by mutableStateOf(false); private set
    var busyCancellable by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var toast by mutableStateOf<String?>(null); private set
    var pending by mutableStateOf<PendingAction?>(null)
    private var toastJob: Job? = null
    private var busyJob: Job? = null
    private var busyToken: Any? = null
    private var busyOnCancel: (() -> Unit)? = null
    fun notify(text: String, durationMs: Long = 1600L) {
        toast = text
        toastJob?.cancel()
        toastJob = scope.launch(Dispatchers.Main.immediate) {
            delay(durationMs)
            toast = null
        }
    }
    fun ask(
        title: String,
        detail: String,
        cancellable: Boolean = false,
        onCancel: (() -> Unit)? = null,
        action: suspend () -> Unit,
    ) {
        pending = PendingAction(title, detail, cancellable, onCancel, action)
    }
    fun cancelBusy() {
        if (!busy || !busyCancellable) return
        val onCancel = busyOnCancel
        busyToken = null
        busyOnCancel = null
        busyCancellable = false
        busy = false
        val job = busyJob
        busyJob = null
        runCatching { onCancel?.invoke() }
        job?.cancel()
    }
    fun run(
        cancellable: Boolean = false,
        onCancel: (() -> Unit)? = null,
        action: suspend () -> Unit,
    ) {
        if (busy) return
        val token = Any()
        busyToken = token
        busy = true
        busyCancellable = cancellable
        busyOnCancel = onCancel
        val job = scope.launch(Dispatchers.Main.immediate) {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (busyToken === token) {
                    message = words("操作失败，请检查连接或会话后重试。", "Action failed. Check your connection or session and retry.")
                }
            } finally {
                if (busyToken === token) {
                    busy = false
                    busyCancellable = false
                    busyOnCancel = null
                    busyJob = null
                    busyToken = null
                }
            }
        }
        if (busyToken === token) busyJob = job
    }
    fun accept() {
        val selected = pending ?: return
        pending = null
        run(cancellable = selected.cancellable, onCancel = selected.onCancel) {
            if (verify()) selected.action()
        }
    }
}

data class PendingAction(
    val title: String,
    val detail: String,
    val cancellable: Boolean = false,
    val onCancel: (() -> Unit)? = null,
    val action: suspend () -> Unit,
)
val LocalActions = staticCompositionLocalOf<UiActions> { error("actions_missing") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> NetworkPage(
    title: String,
    key: Any,
    loader: suspend () -> T,
    headerIcon: ImageVector? = null,
    headerShape: RoundedPolygon = MaterialShapes.Clover4Leaf,
    headerTone: WearActionTone = WearActionTone.Tertiary,
    content: TransformingLazyColumnScope.(T) -> Unit,
) {
    var generation by remember { mutableIntStateOf(0) }
    var value by remember(key) { mutableStateOf<T?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(key, generation) {
        loading = true
        error = false
        try {
            value = loader()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }
    WearPage(title, headerIcon = headerIcon, headerShape = headerShape, headerTone = headerTone) {
        if (loading) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (ValueAnimator.areAnimatorsEnabled()) {
                        ContainedLoadingIndicator(
                            modifier = Modifier.size(40.dp),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        ContainedLoadingIndicator(
                            progress = { 0f },
                            modifier = Modifier.size(40.dp),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                        )
                    }
                    WearNote(words("正在连接 Steam…", "Connecting to Steam…"))
                }
            }
        }
        if (error) {
            item {
                WearInfoCard(
                    text = words("加载失败。请检查网络、时间或重新登录。", "Could not load. Check network, time or sign in again."),
                    icon = Icons.Rounded.WarningAmber,
                    polygon = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                )
            }
        }
        value?.let { content(it) }
        item {
            WearAction(
                words("刷新", "Refresh"),
                enabled = !loading,
                icon = Icons.Rounded.Refresh,
                iconShape = MaterialShapes.Sunny,
            ) { generation++ }
        }
    }
}
