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

    /** 设置页整高左栏：按整列实际高度算出每项高度，首尾分别贴住上下两端。 */
    fun setStretch(value: Boolean) {
        if (stretched == value) return
        stretched = value
        scroll.layoutParams = LinearLayout.LayoutParams(-1, if (value) -1 else -2)
        navigation.layoutParams = FrameLayout.LayoutParams(-1, -2)
        layoutParams = LinearLayout.LayoutParams(-1, if (value) -1 else -2)
        buttons.values.forEach { it.layoutParams = itemParams() }
        requestLayout()
        // 视图已经测量过时立即重排，避免要等下一次交互才对齐。
        if (value) post { applyStretch() }
    }

    private fun applyStretch() {
        if (!stretched) return
        val visible = buttons.values.filter { it.visibility != View.GONE }
        val available = height - paddingTop - paddingBottom
        if (visible.isEmpty() || available <= 0) return
        val gap = dp(6)
        val itemHeight = ((available - gap * visible.size) / visible.size).coerceAtLeast(dp(72))
        buttons.values.forEach { item ->
            item.layoutParams = if (item.visibility == View.GONE) itemParams() else itemParams(itemHeight)
        }
        // 内容超过可视区时仍可滚动，刚好放下时不留多余空白。
        navigation.layoutParams = FrameLayout.LayoutParams(-1, -2)
        requestLayout()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (stretched) applyStretch()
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
        if (stretched) applyStretch()
        L7Ui.refresh(this)
    }

    fun select(destination: String) {
        // 页面切换只更新选中态，复用原有按钮和布局。
        buttons.forEach { (key, button) -> button.isSelected = key == destination }
        L7Ui.refresh(this)
    }
}
