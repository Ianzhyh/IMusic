package com.ianmusica.android.ui.listen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.HomeDensity
import com.ianmusica.android.domain.HomeLayout
import com.ianmusica.android.domain.HomeLayoutDefaults
import com.ianmusica.android.domain.HomeModuleConfig
import com.ianmusica.android.domain.HomeModuleId
import com.ianmusica.android.domain.HomePreset
import com.ianmusica.android.ui.components.IanBottomSheet
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 首页模块设置弹窗（基于 [GlasmioBottomSheet] + [GlasmioGroupedList] + [GlasmioSlider]）。
 */
@Composable
fun HomeModuleSettingsSheet(
    module: HomeModuleConfig,
    defaultTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (HomeModuleConfig) -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    val sheetTitle = stringResource(R.string.home_module_settings)

    var title by rememberSaveable(module.id) { mutableStateOf(module.customTitle.orEmpty()) }
    var count by remember(module.id) { mutableIntStateOf(module.itemCount) }
    var columns by remember(module.id) { mutableIntStateOf(module.columns) }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = sheetTitle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                Text(
                    text = sheetTitle,
                    style = IosTypography.title3,
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = defaultTitle,
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                )
            }

            Spacer(Modifier.height(8.dp))

            GlasmioSectionTitle(
                title = stringResource(R.string.home_module_title),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            GlasmioTextField(
                value = title,
                onValueChange = { title = it.take(30) },
                placeholder = stringResource(R.string.home_module_title_hint),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))

            GlasmioGroupedList {
                IntSettingSliderRow(
                    label = stringResource(R.string.home_module_count),
                    value = count,
                    min = HomeLayoutDefaults.MIN_ITEM_COUNT,
                    max = HomeLayoutDefaults.MAX_ITEM_COUNT,
                    onValueChange = { count = it },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = colors.separator,
                )
                IntSettingSliderRow(
                    label = stringResource(R.string.home_module_columns),
                    value = columns,
                    min = HomeLayoutDefaults.MIN_COLUMNS,
                    max = HomeLayoutDefaults.MAX_COLUMNS,
                    onValueChange = { columns = it },
                )
            }

            Spacer(Modifier.height(18.dp))

            val sheetCanvas = if (colors.isDark) Color(0xFF1C1C1E) else Color.White
            val sheetBtnBackdrop = rememberCanvasBackdrop { drawRect(sheetCanvas) }
            CompositionLocalProvider(
                LocalIosToolbarActionGroup provides null,
                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
            ) {
                BottomNavigationContact(
                    backdrop = sheetBtnBackdrop,
                    fillMaxWidth = true,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                ) {
                    GlassSurface(
                        onClick = onDismiss,
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        backdrop = sheetBtnBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                    Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                    GlassSurface(
                        onClick = {
                            onConfirm(
                                module.copy(
                                    customTitle = title.trim().ifBlank { null },
                                    itemCount = count,
                                    columns = columns,
                                ),
                            )
                        },
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        navigationSurfaceColor = colors.accent.copy(alpha = 0.22f),
                        backdrop = sheetBtnBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_save),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 22.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 首页隐藏模块托盘 + 预设 + 密度 + 卡片圆角 + 恢复默认。
 */
@Composable
fun HomeHiddenTraySheet(
    layout: HomeLayout,
    defaultTitleOf: @Composable (HomeModuleId) -> String,
    onDismiss: () -> Unit,
    onShow: (HomeModuleId) -> Unit,
    onApplyPreset: (HomePreset) -> Unit,
    onReset: () -> Unit,
    onDensityChange: (HomeDensity) -> Unit = {},
    onRadiusChange: (Int) -> Unit = {},
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    var confirmReset by remember { mutableStateOf(false) }
    val sheetTitle = stringResource(R.string.home_hidden_tray_title)

    LaunchedEffect(confirmReset) {
        if (confirmReset) {
            delay(3500L)
            confirmReset = false
        }
    }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = sheetTitle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = sheetTitle,
                style = IosTypography.title3,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            val hidden = layout.hiddenModules
            if (hidden.isEmpty()) {
                Text(
                    text = stringResource(R.string.home_hidden_tray_empty),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            } else {
                GlasmioGroupedList {
                    hidden.forEachIndexed { index, cfg ->
                        GlasmioListRow(
                            title = cfg.customTitle ?: defaultTitleOf(cfg.id),
                            showTopSeparator = index > 0,
                            trailing = {
                                SfIcon(
                                    systemName = "plus.circle.fill",
                                    contentDescription = stringResource(R.string.home_show),
                                    tint = colors.accent,
                                    size = 20.dp,
                                )
                            },
                            onClick = { onShow(cfg.id) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            GlasmioSectionTitle(
                title = stringResource(R.string.home_preset),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            val presetCanvas = if (colors.isDark) Color(0xFF1C1C1E) else Color.White
            val presetBackdrop = rememberCanvasBackdrop { drawRect(presetCanvas) }
            CompositionLocalProvider(
                LocalIosToolbarActionGroup provides null,
                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
            ) {
                BottomNavigationContact(
                    backdrop = presetBackdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                ) {
                    listOf(
                        HomePreset.MINIMAL to stringResource(R.string.home_preset_minimal),
                        HomePreset.DISCOVER to stringResource(R.string.home_preset_discover),
                        HomePreset.MINE to stringResource(R.string.home_preset_mine),
                    ).forEachIndexed { idx, (preset, label) ->
                        if (idx > 0) Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                        GlassSurface(
                            onClick = { onApplyPreset(preset) },
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            backdrop = presetBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                        ) {
                            Text(
                                text = label,
                                style = IosTypography.subheadline,
                                fontWeight = FontWeight.Medium,
                                color = colors.content,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            GlasmioSectionTitle(
                title = stringResource(R.string.home_density),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            GlasmioSegmentedControl(
                items = listOf(
                    HomeDensity.COMPACT to stringResource(R.string.home_density_compact),
                    HomeDensity.STANDARD to stringResource(R.string.home_density_standard),
                    HomeDensity.RELAXED to stringResource(R.string.home_density_relaxed),
                ),
                selected = layout.appearance.density,
                onSelected = onDensityChange,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))

            GlasmioGroupedList {
                IntSettingSliderRow(
                    label = stringResource(R.string.home_card_radius),
                    value = layout.appearance.radiusDp,
                    min = HomeLayoutDefaults.MIN_RADIUS,
                    max = HomeLayoutDefaults.MAX_RADIUS,
                    onValueChange = onRadiusChange,
                )
            }

            Spacer(Modifier.height(14.dp))

            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.home_reset) +
                        if (confirmReset) " · " + stringResource(R.string.action_confirm) else "",
                    leading = {
                        SfIcon("arrow.counterclockwise", null, tint = colors.destructive, size = 18.dp)
                    },
                    onClick = {
                        if (confirmReset) onReset() else confirmReset = true
                    },
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun IntSettingSliderRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
) {
    val colors = LocalGlassColors.current
    var preview by remember(value) { mutableIntStateOf(value) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = IosTypography.body,
                color = colors.content,
            )
            Text(
                text = preview.toString(),
                style = IosTypography.subheadline,
                fontWeight = FontWeight.SemiBold,
                color = colors.accent,
            )
        }
        Spacer(Modifier.height(8.dp))
        GlasmioSlider(
            value = preview.toFloat(),
            onValueChange = { v ->
                preview = v.roundToInt().coerceIn(min, max)
            },
            valueRange = min.toFloat()..max.toFloat(),
            onValueChangeFinished = {
                if (preview != value) onValueChange(preview)
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
