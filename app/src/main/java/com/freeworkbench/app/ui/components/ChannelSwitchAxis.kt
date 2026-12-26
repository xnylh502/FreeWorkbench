package com.freeworkbench.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeworkbench.app.data.model.SwitchHop
import com.freeworkbench.app.data.model.SwitchHopStatus
import com.freeworkbench.app.ui.theme.AmberSoftBg
import com.freeworkbench.app.ui.theme.AmberWarn
import com.freeworkbench.app.ui.theme.CyanActive
import com.freeworkbench.app.ui.theme.CyanSoftBg
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors
import com.freeworkbench.app.ui.theme.RoseError
import com.freeworkbench.app.ui.theme.RoseSoftBg

/**
 * Signature Channel Switch Axis component.
 * Shows every attempted keyless channel hop in sequence, with EVERY node clearly labeled with
 * its exact model ID, provider badge, latency, and rate-limit/failover status.
 */
@Composable
fun ChannelSwitchAxis(
    hops: List<SwitchHop>,
    modifier: Modifier = Modifier,
    alwaysShowRail: Boolean = false,
) {
    if (hops.isEmpty()) return

    val extras = LocalWorkbenchColors.current
    var expanded by remember { mutableStateOf(false) }

    val activeHop = hops.last()
    val isInFlight = activeHop.status == SwitchHopStatus.TRYING ||
        activeHop.status == SwitchHopStatus.QUEUED ||
        activeHop.status == SwitchHopStatus.STREAMING
    val failCount = hops.count { it.status.isFailure() }
    val showAxisRail = alwaysShowRail || isInFlight || hops.size > 1 || expanded

    val railScroll = rememberScrollState()
    LaunchedEffect(hops.size) {
        if (hops.size > 1) {
            railScroll.animateScrollTo(railScroll.maxValue)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "axis_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulse_alpha",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(extras.cardBg.copy(alpha = if (extras.isDark) 0.72f else 0.85f))
            .clickable { expanded = !expanded }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        // Header pill line: winning/current model ID + switch summary + chevron
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val statusColor = activeHop.status.accentColor()
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(if (isInFlight) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(statusColor),
            )

            Text(
                text = activeHop.providerName,
                style = MaterialTheme.typography.labelSmall,
                color = extras.textMuted,
                maxLines = 1,
            )

            Text(
                text = "·",
                style = MaterialTheme.typography.labelSmall,
                color = extras.textMuted,
            )

            Text(
                text = activeHop.modelId,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (failCount > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = AmberSoftBg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "切${failCount}次",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                        )
                    }
                }
            }

            if (activeHop.status == SwitchHopStatus.SUCCESS && activeHop.detail.isNotBlank()) {
                Text(
                    text = activeHop.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldAccent,
                )
            } else if (isInFlight) {
                Text(
                    text = activeHop.detail.take(18),
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanActive,
                    maxLines = 1,
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "展开通道切换轴",
                tint = extras.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }

        // Horizontal Switch Axis rail — explicitly displays EVERY tried model ID in chain order
        AnimatedVisibility(visible = showAxisRail) {
            Column {
                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(railScroll),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    hops.forEachIndexed { index, hop ->
                        SwitchAxisNodeChip(hop = hop, index = index + 1)
                        if (index < hops.lastIndex) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = extras.textMuted.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(14.dp),
                            )
                        }
                    }
                }
            }
        }

        // Expanded vertical diagnostic log for each hop
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                hops.forEachIndexed { idx, hop ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "#${idx + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = extras.textMuted,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${hop.providerName} · ${hop.modelId}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detailText = buildString {
                                append(hop.status.chineseLabel())
                                if (hop.detail.isNotBlank()) {
                                    append(" · ")
                                    append(hop.detail)
                                }
                                if (hop.cooldownSeconds > 0) {
                                    append(" · 冷却 ${hop.cooldownSeconds}s")
                                }
                            }
                            Text(
                                text = detailText,
                                style = MaterialTheme.typography.labelSmall,
                                color = hop.status.accentColor(),
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchAxisNodeChip(hop: SwitchHop, index: Int) {
    val accent = hop.status.accentColor()
    val softBg = hop.status.softBgColor()
    val isLive = hop.status == SwitchHopStatus.TRYING ||
        hop.status == SwitchHopStatus.QUEUED ||
        hop.status == SwitchHopStatus.STREAMING

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = softBg,
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 110.dp, max = 210.dp)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isLive) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                    color = accent,
                )
            } else {
                Icon(
                    imageVector = when (hop.status) {
                        SwitchHopStatus.SUCCESS -> Icons.Rounded.CheckCircle
                        SwitchHopStatus.RATE_LIMITED, SwitchHopStatus.QUOTA_EXHAUSTED -> Icons.Rounded.Schedule
                        SwitchHopStatus.TIMEOUT -> Icons.Rounded.HourglassTop
                        else -> Icons.Rounded.ErrorOutline
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
            }

            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = hop.modelId,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${index}.${hop.providerName} · ${hop.status.shortTag(hop)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun SwitchHopStatus.isFailure(): Boolean = when (this) {
    SwitchHopStatus.RATE_LIMITED,
    SwitchHopStatus.QUOTA_EXHAUSTED,
    SwitchHopStatus.TIMEOUT,
    SwitchHopStatus.FAILED,
    -> true
    else -> false
}

private fun SwitchHopStatus.accentColor(): Color = when (this) {
    SwitchHopStatus.SUCCESS -> EmeraldAccent
    SwitchHopStatus.TRYING, SwitchHopStatus.QUEUED, SwitchHopStatus.STREAMING -> CyanActive
    SwitchHopStatus.RATE_LIMITED, SwitchHopStatus.TIMEOUT -> AmberWarn
    SwitchHopStatus.QUOTA_EXHAUSTED, SwitchHopStatus.FAILED -> RoseError
}

private fun SwitchHopStatus.softBgColor(): Color = when (this) {
    SwitchHopStatus.SUCCESS -> EmeraldSoftBg
    SwitchHopStatus.TRYING, SwitchHopStatus.QUEUED, SwitchHopStatus.STREAMING -> CyanSoftBg
    SwitchHopStatus.RATE_LIMITED, SwitchHopStatus.TIMEOUT -> AmberSoftBg
    SwitchHopStatus.QUOTA_EXHAUSTED, SwitchHopStatus.FAILED -> RoseSoftBg
}

private fun SwitchHopStatus.chineseLabel(): String = when (this) {
    SwitchHopStatus.TRYING -> "连接中"
    SwitchHopStatus.QUEUED -> "队列等待"
    SwitchHopStatus.STREAMING -> "生成中"
    SwitchHopStatus.SUCCESS -> "成功响应"
    SwitchHopStatus.RATE_LIMITED -> "限流自动切换"
    SwitchHopStatus.QUOTA_EXHAUSTED -> "额度满自动切换"
    SwitchHopStatus.TIMEOUT -> "超时自动切换"
    SwitchHopStatus.FAILED -> "异常自动切换"
}

private fun SwitchHopStatus.shortTag(hop: SwitchHop): String = when (this) {
    SwitchHopStatus.SUCCESS -> hop.detail.ifBlank { "成功" }
    SwitchHopStatus.TRYING -> "探测中"
    SwitchHopStatus.QUEUED -> hop.detail.take(14).ifBlank { "排队中" }
    SwitchHopStatus.STREAMING -> "输出中"
    SwitchHopStatus.RATE_LIMITED -> if (hop.cooldownSeconds > 0) "限流 ${hop.cooldownSeconds}s" else "限流"
    SwitchHopStatus.QUOTA_EXHAUSTED -> "额度满"
    SwitchHopStatus.TIMEOUT -> "超时"
    SwitchHopStatus.FAILED -> "已切换"
}
