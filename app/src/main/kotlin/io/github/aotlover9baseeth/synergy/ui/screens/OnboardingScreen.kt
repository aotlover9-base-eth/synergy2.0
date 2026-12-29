package io.github.aotlover9baseeth.synergy.ui.screens

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import io.github.aotlover9baseeth.synergy.R
import io.github.aotlover9baseeth.synergy.designsystem.components.PermissionCard
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustration
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import kotlinx.coroutines.launch

private const val ONBOARDING_PAGE_COUNT = 3
private const val HERO_PAGE_INDEX = 0
private const val PERMISSIONS_PAGE_INDEX = 1
private const val OVERVIEW_PAGE_INDEX = 2

/**
 * Three-page onboarding flow introducing Synergy's layered device controls, plain-language
 * Bluetooth permissions, and Equalizer / Quick Settings / Demo Mode capabilities.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
    onTryDemo: () -> Unit,
    modifier: Modifier = Modifier,
    isBluetoothGranted: Boolean = false,
    onRequestBluetoothPermission: () -> Unit = {},
) {
    val pagerState = rememberPagerState(pageCount = { ONBOARDING_PAGE_COUNT })
    val coroutineScope = rememberCoroutineScope()
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current

    var notificationsGranted by rememberSaveable { mutableStateOf(false) }
    var overlayGranted by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(
                        horizontal = SynergyTheme.spacing.screenMargin,
                        vertical = SynergyTheme.spacing.sm,
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(SynergyTheme.radii.pill),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = SynergyTheme.spacing.sm,
                            vertical = SynergyTheme.spacing.xxs,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Earbuds),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                if (pagerState.currentPage < OVERVIEW_PAGE_INDEX) {
                    TextButton(
                        onClick = {
                            if (hapticsEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(OVERVIEW_PAGE_INDEX)
                            }
                        },
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Text(
                            text = "Skip",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(SynergyTheme.spacing.minTouchTarget))
                }
            }
        },
        bottomBar = {
            OnboardingBottomBar(
                currentPage = pagerState.currentPage,
                pageCount = ONBOARDING_PAGE_COUNT,
                onSelectPage = { targetPage ->
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(targetPage)
                    }
                },
                onBack = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    val previous = (pagerState.currentPage - 1).coerceAtLeast(0)
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(previous)
                    }
                },
                onNext = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    val next = (pagerState.currentPage + 1).coerceAtMost(OVERVIEW_PAGE_INDEX)
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(next)
                    }
                },
                onTryDemo = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onTryDemo()
                },
                onFinish = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onFinish()
                },
            )
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) { page ->
            when (page) {
                HERO_PAGE_INDEX -> OnboardingWelcomePage(
                    isCurrentPage = pagerState.currentPage == HERO_PAGE_INDEX,
                )

                PERMISSIONS_PAGE_INDEX -> OnboardingPermissionsPage(
                    nearbyBluetoothGranted = isBluetoothGranted,
                    notificationsGranted = notificationsGranted,
                    overlayGranted = overlayGranted,
                    onRequestNearbyBluetooth = onRequestBluetoothPermission,
                    onToggleNotifications = { notificationsGranted = !notificationsGranted },
                    onToggleOverlay = { overlayGranted = !overlayGranted },
                )

                else -> OnboardingOverviewPage()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingWelcomePage(
    isCurrentPage: Boolean,
) {
    val reducedMotion = SynergyMotion.isReducedMotion()
    val lidOpenAnim = remember { Animatable(if (reducedMotion) 1f else 0.15f) }
    val budLiftAnim = remember { Animatable(if (reducedMotion) 0.55f else 0f) }
    val lidSpec = SynergyMotion.spatialSlow<Float>()
    val liftSpec = SynergyMotion.spatialDefault<Float>()

    LaunchedEffect(isCurrentPage, reducedMotion) {
        if (reducedMotion) {
            lidOpenAnim.snapTo(1f)
            budLiftAnim.snapTo(0.55f)
        } else if (isCurrentPage) {
            lidOpenAnim.snapTo(0.15f)
            budLiftAnim.snapTo(0f)
            lidOpenAnim.animateTo(targetValue = 1f, animationSpec = lidSpec)
            budLiftAnim.animateTo(targetValue = 0.55f, animationSpec = liftSpec)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.lg,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.lg, Alignment.CenterVertically),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.hero),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = SynergyTheme.spacing.xl),
                contentAlignment = Alignment.Center,
            ) {
                DeviceIllustration(
                    kind = DeviceIllustrationKind.EARBUDS,
                    noiseMode = NoiseMode.NOISE_CANCELLING,
                    isConnected = true,
                    lidOpenFraction = lidOpenAnim.value,
                    budLiftFraction = budLiftAnim.value,
                    modifier = Modifier.size(SynergyTheme.spacing.xl * 6),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Text(
                text = "All your audio, one place",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Live battery rings, noise modes, and custom sound across earbuds, headphones, and speakers without vendor bloat.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(
                SynergyTheme.spacing.xs,
                Alignment.CenterHorizontally,
            ),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            OnboardingHighlightPill(iconRes = SynergyIcons.Anc, label = "Noise control")
            OnboardingHighlightPill(iconRes = SynergyIcons.Bolt, label = "Honest battery")
            OnboardingHighlightPill(iconRes = SynergyIcons.Block, label = "No ads or tracking")
        }
    }
}

@Composable
private fun OnboardingPermissionsPage(
    nearbyBluetoothGranted: Boolean,
    notificationsGranted: Boolean,
    overlayGranted: Boolean,
    onRequestNearbyBluetooth: () -> Unit,
    onToggleNotifications: () -> Unit,
    onToggleOverlay: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.md,
            ),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            Text(
                text = "Permissions, explained",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Review each permission in plain language. Toggle them here to preview the setup flow.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PermissionCard(
            title = "Nearby Bluetooth devices (Required)",
            rationale = "Discovers paired audio gear, reads real battery levels, and sends ANC or transparency commands.",
            iconRes = SynergyIcons.Bluetooth,
            isGranted = nearbyBluetoothGranted,
            actionLabel = "Grant Bluetooth permission",
            onAction = onRequestNearbyBluetooth,
        )

        PermissionCard(
            title = "Notifications (Optional)",
            rationale = "Shows an optional quick-control shade when connected and alerts if battery drops below 15%.",
            iconRes = SynergyIcons.Volume,
            isGranted = notificationsGranted,
            actionLabel = "Enable notifications",
            onAction = onToggleNotifications,
        )

        PermissionCard(
            title = "Display over other apps (Optional)",
            rationale = "Shows an optional connect pop-up card when you open your earbuds case near your phone.",
            iconRes = SynergyIcons.Earbuds,
            isGranted = overlayGranted,
            actionLabel = "Enable connect pop-up",
            onAction = onToggleOverlay,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Check),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.lg),
                )
                Text(
                    text = "No internet permission. Nothing leaves your phone.",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

@Composable
private fun OnboardingOverviewPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.md,
            ),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            Text(
                text = "Built for daily listening",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Jump straight into your paired audio devices or explore every screen safely in Demo Mode.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OverviewFeatureCard(
            iconRes = SynergyIcons.Equalizer,
            title = "10-Band Equalizer",
            body = "Drag the spline curve, switch between Phone and Device EQ engines, and avoid double-EQ stacking.",
            accentColor = MaterialTheme.colorScheme.primaryContainer,
            onAccentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        OverviewFeatureCard(
            iconRes = SynergyIcons.Sliders,
            title = "Quick Settings & Widget",
            body = "Toggle Noise Cancelling, Normal, Transparency, or Adaptive straight from Quick Settings or Home.",
            accentColor = MaterialTheme.colorScheme.secondaryContainer,
            onAccentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        OverviewFeatureCard(
            iconRes = SynergyIcons.Demo,
            title = "Interactive Demo Mode",
            body = "Test 6 simulated audio devices, pending-state rollbacks, and all 8 Home states with zero hardware.",
            accentColor = MaterialTheme.colorScheme.tertiaryContainer,
            onAccentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun OverviewFeatureCard(
    @DrawableRes iconRes: Int,
    title: String,
    body: String,
    accentColor: Color,
    onAccentColor: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            Surface(
                modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
                shape = RoundedCornerShape(SynergyTheme.radii.segmentSelected),
                color = accentColor,
                contentColor = onAccentColor,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.lg),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OnboardingHighlightPill(
    @DrawableRes iconRes: Int,
    label: String,
) {
    Surface(
        shape = RoundedCornerShape(SynergyTheme.radii.pill),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SynergyTheme.spacing.sm,
                vertical = SynergyTheme.spacing.xs,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SynergyTheme.spacing.md),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun OnboardingBottomBar(
    currentPage: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onTryDemo: () -> Unit,
    onFinish: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.md,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            PagerDotIndicators(
                currentPage = currentPage,
                pageCount = pageCount,
                onSelectPage = onSelectPage,
            )

            if (currentPage < OVERVIEW_PAGE_INDEX) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (currentPage > HERO_PAGE_INDEX) {
                        FilledTonalButton(
                            onClick = onBack,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                        ) {
                            Text(
                                text = "Back",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Button(
                        onClick = onNext,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Text(
                            text = "Next",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    Button(
                        onClick = onFinish,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Text(
                            text = "Get started",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    FilledTonalButton(
                        onClick = onTryDemo,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Demo),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                        )
                        Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                        Text(
                            text = "Try Demo mode",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PagerDotIndicators(
    currentPage: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val isSelected = index == currentPage
            val dotWidth by animateDpAsState(
                targetValue = if (isSelected) SynergyTheme.spacing.lg else SynergyTheme.spacing.xs,
                animationSpec = SynergyMotion.spatialFast(),
                label = "onboarding_dot_width_$index",
            )
            val dotColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                animationSpec = SynergyMotion.effectsFast(),
                label = "onboarding_dot_color_$index",
            )

            Box(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = SynergyTheme.spacing.minTouchTarget,
                        minHeight = SynergyTheme.spacing.minTouchTarget,
                    )
                    .clip(CircleShape)
                    .clickable(role = Role.Tab) { onSelectPage(index) }
                    .semantics {
                        contentDescription = "Page ${index + 1} of $pageCount"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(dotWidth.coerceAtLeast(SynergyTheme.spacing.xs))
                        .height(SynergyTheme.spacing.xs)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }
}

@Preview(
    name = "Light",
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
private fun OnboardingLightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        OnboardingScreen(
            onFinish = {},
            onTryDemo = {},
        )
    }
}

@Preview(
    name = "Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun OnboardingDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        OnboardingScreen(
            onFinish = {},
            onTryDemo = {},
        )
    }
}
