package com.shilapi.xcertplay

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.shilapi.xcertplay.host.R

/** 一级入口固定在左栏；设置页把同一组按钮撑满整列，形成上下两端对齐的竖排菜单。 */
internal class L7NavigationRail(context: Context, onSelect: (String) -> Unit) : LinearLayout(context) {
    private val buttons = mutableMapOf<String, View>()
    private var connected = false
    private var stretched = false
    private val navigation = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context)
    private fun dp(value: Int) = L7Components.dp(context, value)
    private val connectionDot = View(context).apply {
        visibility = View.INVISIBLE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        L7Ui.bind(this) {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(context.getColor(R.color.product_ui_connected))
                setStroke(L7Components.dp(context, 2), context.getColor(R.color.product_ui_surface))
            }
        }
    }

    init {
        val resources = context.resources
        orientation = VERTICAL
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(0, dp(10), 0, dp(10))
        val items = listOf(
            Triple("home", R.string.l7_nav_picture, R.drawable.ic_l7_projection),
            Triple("reconnect", R.string.l7_nav_reconnect, R.drawable.ic_l7_refresh),
            Triple("connection", R.string.l7_nav_connect, R.drawable.ic_l7_connection),
            Triple("preferences", R.string.l7_nav_preferences, R.drawable.ic_l7_preferences),
            Triple("app-settings", R.string.l7_nav_app, R.drawable.ic_l7_settings),
            Triple("other", R.string.l7_nav_other, R.drawable.ic_l7_more),
            Triple("car-home", R.string.l7_nav_car_home, R.drawable.ic_l7_home),
            Triple("exit", R.string.l7_nav_exit, R.drawable.ic_l7_exit),
        )
        for ((key, title, icon) in items) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = resources.getDimensionPixelSize(R.dimen.l7_nav_item_height)
                setPadding(dp(4), dp(13), dp(4), dp(13))
                L7Ui.bind(this) {
                    background = RippleDrawable(ColorStateList.valueOf(context.getColor(R.color.product_ui_ripple)),
                        L7Ui.rounded(context, if (isSelected) context.getColor(R.color.product_ui_selected) else Color.TRANSPARENT,
                            4), null)
                }
                isFocusable = true
                isClickable = true
                isSelected = key == "home"
                // 已连接时才出现独立的「重连」入口，未连接时左栏只保留一个「连接」。
                if (key == "reconnect") visibility = View.GONE
                contentDescription = context.getString(title)
                setOnClickListener { onSelect(key) }
            }
            val iconSize = resources.getDimensionPixelSize(R.dimen.l7_nav_icon_size)
            fun foreground() = context.getColor(when {
                key == "home" && connected -> R.color.product_ui_connected
                item.isSelected -> R.color.product_ui_accent
                else -> R.color.product_ui_text
            })
            val iconFrame = FrameLayout(context)
            iconFrame.addView(ImageView(context).apply {
                setImageResource(icon)
                L7Ui.bind(this) { imageTintList = ColorStateList.valueOf(foreground()) }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(-1, -1))
            // 状态点覆盖在图标角上，不挤动图标或文字，也不改变菜单尺寸。
            if (key == "home") iconFrame.addView(connectionDot,
                FrameLayout.LayoutParams(dp(13), dp(13), Gravity.TOP or Gravity.END))
            item.addView(iconFrame, LinearLayout.LayoutParams(iconSize, iconSize))
            item.addView(TextView(context).apply {
                setText(title)
                textSize = 19f
                gravity = Gravity.CENTER
                L7Ui.bind(this) { setTextColor(foreground()) }
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            navigation.addView(item, itemParams())
            buttons[key] = item
        }
        // 小窗口和大字体时侧栏可独立滚动，保持所有入口可达。
        scroll.addView(navigation, FrameLayout.LayoutParams(-1, -2))
        addView(scroll, LinearLayout.LayoutParams(-1, -2))
        L7Ui.refresh(this)
    }

    private fun itemParams(height: Int = -2) = LinearLayout.LayoutParams(-1, height).apply {
        setMargins(dp(8), 0, dp(8), dp(6))
    }

    /**
     * 设置页整高左栏：可见入口按权重均分整列。
     *
     * 这里必须交给 LinearLayout 在每次布局时现算，不能预先算好每项像素高度：条目高度取决于左栏高度，
     * 左栏高度又取决于底板内边距，而内边距是按底部系统栏覆盖量在布局过程中改写的。缓存像素值会把这个
     * 循环锁在改内边距之前的旧高度上，末项就被压在系统栏下面。
     */
    fun setStretch(value: Boolean) {
        if (stretched == value) return
        stretched = value
        scroll.isFillViewport = value
        scroll.layoutParams = LinearLayout.LayoutParams(-1, if (value) -1 else -2)
        // fillViewport 会把内容撑到可视高度，权重条目再在这个高度上均分。
        navigation.layoutParams = FrameLayout.LayoutParams(-1, -2)
        layoutParams = LinearLayout.LayoutParams(-1, if (value) -1 else -2)
        applyItems()
        requestLayout()
    }

    /** 可见入口变化后重新分配权重：隐藏「重连」时其余入口自动重新均分。 */
    fun restretch() {
        if (!stretched) return
        applyItems()
        requestLayout()
    }

    private fun applyItems() {
        buttons.values.forEach { item ->
            item.layoutParams = if (stretched && item.visibility != View.GONE) stretchedParams() else itemParams()
        }
    }

    private fun stretchedParams() = LinearLayout.LayoutParams(-1, 0, 1f).apply {
        setMargins(dp(8), 0, dp(8), dp(6))
    }

    fun setConnected(value: Boolean) {
        if (connected == value) return
        connected = value
        connectionDot.visibility = if (value) View.VISIBLE else View.INVISIBLE
        buttons["reconnect"]?.visibility = if (value) View.VISIBLE else View.GONE
        buttons["home"]?.let {
            it.contentDescription = context.getString(if (value) R.string.l7_nav_picture_connected else R.string.l7_nav_picture)
            L7Ui.refresh(it)
        }
        // 重连入口出现或消失会改变条目数量，整高左栏需要重新均分。
        restretch()
        L7Ui.refresh(this)
    }

    fun select(destination: String) {
        // 页面切换只更新选中态，复用原有按钮和布局。
        buttons.forEach { (key, button) -> button.isSelected = key == destination }
        L7Ui.refresh(this)
    }
}
