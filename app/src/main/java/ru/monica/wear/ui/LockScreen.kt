package ru.monica.wear.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.*
import ru.monica.wear.R

/** No account metadata is needed until the system credential has opened the vault. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LockScreen(
    deviceSecure: Boolean,
    phase: UnlockPhase,
    onUnlock: () -> Unit,
    onSetUpLock: () -> Unit,
) {
    val scroll = rememberScrollState()
    val largeText = LocalDensity.current.fontScale > 1.1f
    val unlocking = phase.busy
    val readError = phase == UnlockPhase.ReadFailed
    val isErrorState = (readError || phase == UnlockPhase.VerificationFailed) && deviceSecure

    val status = when {
        phase == UnlockPhase.Verifying -> words("验证中…", "Verifying…")
        phase == UnlockPhase.Opening -> words("正在打开…", "Opening…")
        !deviceSecure -> words("先设置手表锁", "Set a watch lock")
        readError -> words("无法读取数据", "Can't read data")
        phase == UnlockPhase.VerificationFailed -> words("验证未完成", "Couldn't verify")
        else -> words("应用已锁定", "App locked")
    }
    val action = when {
        unlocking -> words("请稍候", "Please wait")
        !deviceSecure -> words("设置锁", "Set up lock")
        readError || phase == UnlockPhase.Cancelled || phase == UnlockPhase.VerificationFailed -> words("重新验证", "Try again")
        else -> words("解锁应用", "Unlock")
    }
    val method = when {
        phase == UnlockPhase.Verifying -> words("系统验证", "System lock")
        phase == UnlockPhase.Opening -> words("读取数据", "Reading data")
        !deviceSecure -> words("系统设置", "Settings")
        phase == UnlockPhase.Cancelled -> words("验证已取消", "Canceled")
        phase == UnlockPhase.VerificationFailed -> stringResource(R.string.watch_lock_unavailable)
        else -> words("手表系统锁", "Watch lock")
    }

    val animEnabled = ValueAnimator.areAnimatorsEnabled()
    val emblemRotation: Float = if (deviceSecure && animEnabled && !unlocking) {
        val transition = rememberInfiniteTransition(label = "lock-dial-spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 28_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "lock-angle",
        )
        angle
    } else {
        0f
    }

    val dialShape = MaterialShapes.Sunny.toShape()
    val pillShape = RoundedCornerShape(14.dp)

    // This entry owns its header. A curved clock would overlap the brand when large text scrolls.
    ScreenScaffold(scrollState = scroll, contentPadding = PaddingValues(0.dp), timeText = {}) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val viewportHeight = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .requestFocusOnHierarchyActive()
                    .rotaryScrollable(RotaryScrollableDefaults.behavior(scrollableState = scroll), remember { FocusRequester() })
                    .verticalScroll(scroll)
                    .heightIn(min = viewportHeight)
                    .padding(horizontal = 22.dp)
                    .padding(top = if (largeText || readError) 22.dp else 14.dp,
                        bottom = if (largeText || readError || !deviceSecure) 22.dp else 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    "Monica",
                    Modifier.testTag("lock-brand"),
                    fontFamily = expressiveFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (largeText) 17.sp else 19.sp,
                    lineHeight = if (largeText) 19.sp else 21.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                if (deviceSecure) Spacer(Modifier.height(if (largeText) 2.dp else 4.dp))

                // Rotating M3E scalloped lock emblem + mini Pentagon shield badge.
                val emblemSize = if (largeText) 28.dp else 38.dp
                if (deviceSecure) Box(
                    Modifier.size(emblemSize).testTag("lock-emblem").clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    if (unlocking) {
                        if (animEnabled) ContainedLoadingIndicator(Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.primaryContainer, indicatorColor = MaterialTheme.colorScheme.primary)
                        else ContainedLoadingIndicator(progress = { 0f }, modifier = Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.primaryContainer, indicatorColor = MaterialTheme.colorScheme.primary)
                    } else {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { rotationZ = emblemRotation }
                                .clip(dialShape)
                                .background(
                                    if (isErrorState) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                                    dialShape,
                                ),
                        )
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(if (largeText) 14.dp else 18.dp),
                            tint = if (isErrorState) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        if (!largeText) {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.Shield,
                                size = 15.dp,
                                iconSize = 8.dp,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopStart).offset(x = (-1).dp, y = (-1).dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(if (largeText) 3.dp else 5.dp))

                // Compact M3E status capsule pill (echoing the reference "已锁定" pill).
                Row(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(
                            if (isErrorState) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            pillShape,
                        )
                        .border(
                            BorderStroke(
                                1.dp,
                                if (isErrorState) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            ),
                            pillShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    Text(
                        status,
                        Modifier
                            .testTag("lock-status")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        color = if (isErrorState) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }

                Spacer(Modifier.height(if (largeText) 6.dp else 7.dp))

                Button(
                    onClick = if (deviceSecure) onUnlock else onSetUpLock,
                    enabled = !unlocking,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("lock-action"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    secondaryLabel = {
                        Text(
                            method,
                            Modifier.fillMaxWidth().testTag("lock-method"),
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                    },
                    label = {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                when {
                                    !deviceSecure -> Icons.Rounded.Settings
                                    readError || phase == UnlockPhase.Cancelled || phase == UnlockPhase.VerificationFailed -> Icons.Rounded.Refresh
                                    else -> Icons.Rounded.LockOpen
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                action,
                                Modifier.weight(1f, fill = false).testTag("lock-action-label"),
                                textAlign = TextAlign.Center,
                            )
                        }
                    },
                )

                if (!deviceSecure || readError) {
                    Spacer(Modifier.height(if (deviceSecure) 10.dp else 4.dp))
                    Text(
                        if (!deviceSecure) {
                            stringResource(R.string.watch_lock_setup)
                        } else {
                            words("原始文件已保留。请检查设备密钥或恢复备份。", "Your original file is preserved. Check device keys or restore a backup.")
                        },
                        (if (deviceSecure) Modifier.fillMaxWidth() else Modifier.widthIn(max = viewportHeight * 0.58f))
                            .testTag("lock-guidance"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
