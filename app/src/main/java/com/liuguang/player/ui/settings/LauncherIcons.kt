package com.liuguang.player.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.liuguang.player.R
import com.liuguang.player.ui.components.lg.*
import com.liuguang.player.ui.theme.LgTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LauncherIcon(val id: String, val name: String, @DrawableRes val preview: Int)

internal val launcherIcons = listOf(
    LauncherIcon("00", "默认", R.drawable.icon_preview_00),
    LauncherIcon("01", "曜石橙", R.drawable.icon_preview_01),
    LauncherIcon("02", "极光蓝", R.drawable.icon_preview_02),
    LauncherIcon("03", "朱砂", R.drawable.icon_preview_03),
    LauncherIcon("04", "松石绿", R.drawable.icon_preview_04),
    LauncherIcon("05", "日光黄", R.drawable.icon_preview_05),
    LauncherIcon("06", "暮紫", R.drawable.icon_preview_06),
    LauncherIcon("07", "海盐", R.drawable.icon_preview_07),
    LauncherIcon("08", "珊瑚", R.drawable.icon_preview_08),
    LauncherIcon("09", "铂银", R.drawable.icon_preview_09),
    LauncherIcon("10", "冰川青", R.drawable.icon_preview_10),
    LauncherIcon("11", "落日放映", R.drawable.icon_preview_11),
    LauncherIcon("12", "极夜", R.drawable.icon_preview_12),
    LauncherIcon("13", "熔金", R.drawable.icon_preview_13),
    LauncherIcon("14", "青柠浪", R.drawable.icon_preview_14),
    LauncherIcon("15", "云霞", R.drawable.icon_preview_15),
    LauncherIcon("16", "蓝调", R.drawable.icon_preview_16),
    LauncherIcon("17", "红移", R.drawable.icon_preview_17),
    LauncherIcon("18", "孔雀蓝", R.drawable.icon_preview_18),
    LauncherIcon("19", "星芒", R.drawable.icon_preview_19),
    LauncherIcon("20", "橘子汽水", R.drawable.icon_preview_20),
    LauncherIcon("21", "克莱因蓝", R.drawable.icon_preview_21),
    LauncherIcon("22", "朱橘", R.drawable.icon_preview_22),
    LauncherIcon("23", "松针", R.drawable.icon_preview_23),
    LauncherIcon("24", "淡丁香", R.drawable.icon_preview_24),
    LauncherIcon("25", "墨黑", R.drawable.icon_preview_25),
    LauncherIcon("26", "印章红", R.drawable.icon_preview_26),
    LauncherIcon("27", "天际蓝", R.drawable.icon_preview_27),
    LauncherIcon("28", "莓果", R.drawable.icon_preview_28),
    LauncherIcon("29", "电光绿", R.drawable.icon_preview_29),
    LauncherIcon("30", "深海珊瑚", R.drawable.icon_preview_30),
    LauncherIcon("31", "番茄红", R.drawable.icon_preview_31),
    LauncherIcon("32", "柿子橙", R.drawable.icon_preview_32),
    LauncherIcon("33", "覆盆子", R.drawable.icon_preview_33),
    LauncherIcon("34", "葡萄紫", R.drawable.icon_preview_34),
    LauncherIcon("35", "群青", R.drawable.icon_preview_35),
    LauncherIcon("36", "孔雀绿", R.drawable.icon_preview_36),
    LauncherIcon("37", "丹宁蓝", R.drawable.icon_preview_37),
    LauncherIcon("38", "夜光橙", R.drawable.icon_preview_38),
    LauncherIcon("39", "奶油红", R.drawable.icon_preview_39),
    LauncherIcon("40", "琥珀黄", R.drawable.icon_preview_40),
    LauncherIcon("41", "潮汐", R.drawable.icon_preview_41),
)

internal fun iconChanges(previous: Set<LauncherIcon>, target: LauncherIcon) = buildList {
    if (target !in previous) add(target to PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    for (old in previous - target) add(old to PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
}

// PackageManager persists alias states across restarts and upgrades. Never disable MainActivity.
internal class LauncherIcons(context: Context) {
    private val pm = context.packageManager
    private val pkg = context.packageName
    private val components = launcherIcons.associateWith { ComponentName(pkg, "$pkg.Icon${it.id}") }

    @Suppress("DEPRECATION")
    private fun active(): Set<LauncherIcon> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val names = pm.queryIntentActivities(intent, 0).map { it.activityInfo.name }.toSet()
        return components.filterValues { it.className in names }.keys
    }

    fun current() = active().singleOrNull()

    fun select(icon: LauncherIcon) {
        val changes = iconChanges(active(), icon).map { (item, state) -> components.getValue(item) to state }
        if (changes.isEmpty()) return
        val flags = PackageManager.DONT_KILL_APP
        if (Build.VERSION.SDK_INT >= 33) {
            pm.setComponentEnabledSettings(changes.map { (component, state) ->
                PackageManager.ComponentEnabledSetting(component, state, flags)
            })
        } else {
            // New launcher first so an interrupted change cannot leave the app inaccessible.
            for ((component, state) in changes) pm.setComponentEnabledSetting(component, state, flags)
        }
        check(current() == icon) { "Unexpected launcher state after switching to ${icon.id}" }
    }
}

@Composable
internal fun LauncherIconSetting(manager: LauncherIcons, current: LauncherIcon?, onChange: (LauncherIcon?) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val banner = LocalLgBannerState.current
    val colors = LgTheme.colors
    LgGroupedSection(warmTint = true) {
        LgGroupedRow(
            title = "桌面图标",
            leadingIconRes = R.drawable.ic_lg_home_outline,
            warmTint = true,
            trailing = LgRowTrailing.Chevron(current?.name),
            showDivider = false,
            onClick = { visible = true },
        )
    }
    LgBottomSheet(visible = visible, title = "桌面图标", onDismiss = { if (!busy) visible = false }) {
        Text(
            text = when {
                busy -> "正在更换图标…"
                failed -> "更换失败，请检查系统桌面权限"
                else -> "轻点即可更换，部分桌面可能稍后刷新"
            },
            modifier = Modifier.padding(horizontal = 18.dp),
            color = colors.label2,
            style = LgTheme.type.footnote,
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(74.dp),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val groups: List<Pair<String, Iterable<Int>>> = listOf("经典" to listOf(0, 41), "精选" to 1..10, "流光渐变" to 11..20, "纯色" to 21..30, "双色" to 31..40)
            for ((title, indexes) in groups) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(title, Modifier.padding(start = 6.dp, top = 6.dp), color = colors.label, style = LgTheme.type.headline)
                }
                items(indexes.map { launcherIcons[it] }, key = { it.id }) { icon ->
                    val selected = current == icon
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        modifier = Modifier.clip(shape)
                            .selectable(selected, enabled = !busy, role = Role.RadioButton) {
                                if (busy) return@selectable
                                busy = true
                                failed = false
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { runCatching { manager.select(icon) } }
                                    busy = false
                                    if (result.isSuccess) {
                                        onChange(icon)
                                        visible = false
                                        banner?.show("已选择${icon.name}图标", LgBannerTone.Success)
                                    } else {
                                        Log.w("LauncherIcons", "Icon switch failed", result.exceptionOrNull())
                                        failed = true
                                        onChange(manager.current())
                                    }
                                }
                            }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Image(
                            painterResource(icon.preview), null,
                            Modifier.size(60.dp)
                                .then(if (selected) Modifier.border(2.dp, colors.tint, shape) else Modifier)
                                .padding(4.dp).clip(RoundedCornerShape(12.dp)),
                        )
                        Text(
                            if (icon.id == "00" && !selected) "恢复默认" else icon.name,
                            style = LgTheme.type.caption1, color = if (selected) colors.tint else colors.label,
                        )
                    }
                }
            }
        }
    }
}
