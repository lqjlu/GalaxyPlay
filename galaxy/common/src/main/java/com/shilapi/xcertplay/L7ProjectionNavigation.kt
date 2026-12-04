package com.shilapi.xcertplay

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.shilapi.xcertplay.host.R
import kotlin.math.abs

/** 投屏上方的导航浮层；改变可见性不挤压 Surface，也不截获收起状态下的画面触控。 */
internal class L7ProjectionNavigation(
    context: Context,
    private val releaseTouches: () -> Unit,
    private val projection: Boolean = false,
    private val returnHome: () -> Unit = {},
    navigate: (String) -> Unit,
) : FrameLayout(context) {
    companion object {
        private const val MENU_WIDTH = 132
        private const val MENU_INSET = 16
        /** 底部系统栏入场动画结束后再复读一次的延迟，避免首帧按整屏高度定格。 */
        private const val BOTTOM_RECHECK_DELAY_MS = 500L
        fun settingsColumnWidth(context: Context) = L7Components.dp(context, MENU_WIDTH + MENU_INSET * 2)
    }

    private val scrim = View(context)
    /** 诊断用实例标识：同一进程里设置页与投屏各有一个浮层，日志必须能区分。 */
    private val tag = "nav@" + Integer.toHexString(System.identityHashCode(this))
    private val panel = LinearLayout(context)
    private val navigation = L7NavigationRail(context) { destination ->
        if (destination != "exit") collapse()
        navigate(destination)
    }
    internal val handle = ImageButton(context)
    /** 应用内左栏始终是整高固定列；只有投屏浮层保留可收起的悬浮卡片。 */
    private val column = !projection
    private var settingsPage = false
    private var connected = false
    private var floatingEnabled = L7FloatingNavigationPreferences.inAppEnabled(context)
    internal var expanded = true
        private set
    private var position = L7FloatingNavigationPreferences.position(context)
    /** 底部系统栏占用的高度；整高左栏要把它让出去，否则末项会被压在栏下。 */
    private var bottomInset = 0
    private var downX = 0f
    private var downY = 0f
    private var originX = 0f
    private var originY = 0f
    private var dragging = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private fun dp(value: Int) = L7Components.dp(context, value)

    init {
        scrim.setBackgroundColor(0x22000000)
        scrim.setOnClickListener { collapse() }
        addView(scrim, LayoutParams(-1, -1))
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        L7MenuSurface.navigation(panel)
        panel.addView(navigation, LinearLayout.LayoutParams(-1, -2))
        // 菜单固定在窗口左上角；只有收起后的入口图标跟随拖动位置。
        addView(panel, LayoutParams(dp(MENU_WIDTH), -2, Gravity.TOP or Gravity.START).apply {
            setMargins(dp(MENU_INSET), dp(MENU_INSET), dp(MENU_INSET), dp(MENU_INSET))
        })
        handle.apply {
            contentDescription = context.getString(R.string.l7_rail_expand)
            L7MenuSurface.handle(this)
            setOnClickListener { expand() }
            setOnTouchListener { _, event -> drag(event) }
        }
        addView(handle, LayoutParams(dp(64), dp(64)))
        // 车机底部系统栏是独立窗口：内容区被系统内缩时它不覆盖窗口，从全屏投屏切回时又会盖上来。
        // 只按"本视图底边实际被盖住多少"补偿，两种布局都不会重复内缩。
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            refreshBottomInset()
            insets
        }
        updatePanelLayout()
        refreshAppearance()
        showExpanded(true)
    }

    fun setConnected(value: Boolean) {
        if (connected == value) return
        connected = value
        navigation.setConnected(value)
        showExpanded(!value)
    }

    fun expand() {
        // 核心宿主将返回键委托到这里；隐藏应用内菜单时沿用首页路由，不停止会话。
        if (projection && !L7FloatingNavigationPreferences.inAppEnabled(context)) returnHome()
        else showExpanded(true)
    }
    fun collapse() = showExpanded(false)
    fun refreshAppearance() {
        val enabled = L7FloatingNavigationPreferences.inAppEnabled(context)
        if (floatingEnabled != enabled) {
            floatingEnabled = enabled
            showExpanded(if (enabled) !connected else expanded)
        }
        handle.alpha = 1f - L7FloatingNavigationPreferences.transparency(context) / 100f
        position = L7FloatingNavigationPreferences.position(context)
        positionHandle()
        L7Ui.refresh(this)
    }

    fun showPage(page: String) {
        val wasSettings = settingsPage
        settingsPage = L7Routes.navigation(page) == "settings"
        if (wasSettings != settingsPage) updatePanelLayout()
        navigation.select(if (settingsPage) L7Routes.navigationItem(page) else "home")
        showExpanded(if (wasSettings && !settingsPage) false else expanded)
    }

    /** 底部系统栏覆盖的高度变化后重新分配左栏；系统栏读数与回归共用同一入口。 */
    internal fun updateBottomInset(value: Int) {
        if (bottomInset == value) return
        L7DebugLog.record("$tag bottom col=$column covered=$value h=$height")
        bottomInset = value
        updatePanelLayout()
        // 底板内边距变了左栏会被重新测量；尺寸恰好没变时 onSizeChanged 不回调，主动补一次均分。
        navigation.restretch()
    }

    /**
     * 本视图底边实际被底部系统栏盖住的高度。
     *
     * 车机底部系统栏是不透明独立窗口，这里有两种共存状态：内容区被系统内缩时本视图是 1784，系统栏
     * 不覆盖它；从全屏投屏切回时窗口仍是整屏 1920，系统栏就压在最下面 136px 上。只按“本视图是否
     * 与屏幕同高”判断：可见显示帧在系统栏入场动画期间会读到中间值，用差值算会出现多算或漏算。
     */
    private fun coveredBottom(): Int {
        if (!isAttachedToWindow) return bottomInset
        val display = displayHeight()
        if (display <= 0 || height <= 0) return bottomInset
        // 只有高度与屏幕一致才算“铺满整屏”；测试或小窗口里高度和屏幕差得远，不能当整屏处理。
        val fullHeight = abs(height - display) <= display / 100
        val bar = if (fullHeight) systemBarHeight() else 0
        return bar.coerceIn(0, display / 8)
    }

    /** 屏幕高度与系统栏高度取 display 级读数：不受本窗口是否整屏（decorFitsSystemWindows）影响。 */
    private fun displayHeight(): Int = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            windowManager()?.maximumWindowMetrics?.bounds?.height() ?: Resources.getSystem().displayMetrics.heightPixels
        else -> Resources.getSystem().displayMetrics.heightPixels
    }

    private fun systemBarHeight(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bar = windowManager()?.maximumWindowMetrics?.windowInsets
                ?.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())?.bottom ?: 0
            if (bar > 0) return bar
        }
        // 窗口级 insets 只在系统派发过之后才有效，作为次选。
        return ViewCompat.getRootWindowInsets(this)
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
    }

    private fun windowManager(): WindowManager? = context.getSystemService(WindowManager::class.java)

    private fun refreshBottomInset() {
        if (!isAttachedToWindow) return
        val before = bottomInset
        updateBottomInset(coveredBottom())
        // 覆盖量是在本帧布局过程中定的，底板子视图已按旧内边距测完；补一帧让左栏按新高度重新均分。
        if (bottomInset != before) post { updatePanelLayout() }
    }

    private fun updatePanelLayout() {
        // 五个按钮复用原实例和坐标；应用内把底板延伸为整高左栏，投屏时保持紧凑悬浮卡片。
        val inset = dp(MENU_INSET)
        panel.layoutParams = LayoutParams(
            if (column) settingsColumnWidth(context) else dp(MENU_WIDTH),
            if (column) -1 else -2, Gravity.TOP or Gravity.START,
        ).apply {
            val margin = if (column) 0 else inset
            setMargins(margin, margin, margin, margin)
        }
        val padding = if (column) inset else 0
        // 整高左栏把底部系统栏的高度计入内边距，末项落在这段之上而不是栏下。
        panel.setPadding(padding, padding, padding, if (column) padding + bottomInset else padding)
        // 内边距数值没变时 setPadding 不会请求布局，但上一帧可能是按旧内边距测量的，这里无条件重排。
        panel.requestLayout()
        if (column) L7SettingsStyle.navigation(panel) else L7MenuSurface.navigation(panel)
        // 整高左栏让入口沿竖直方向均分，首尾贴住两端。
        navigation.setStretch(column)
    }

    private fun showExpanded(value: Boolean) {
        releaseTouches()
        floatingEnabled = L7FloatingNavigationPreferences.inAppEnabled(context)
        val hidden = projection && !floatingEnabled
        val fixedMenu = !projection && !floatingEnabled
        // 应用内左栏是常驻整高列，不参与收起；投屏浮层仍按开关与选中状态显示。
        expanded = !hidden && (column || value || fixedMenu)
        panel.visibility = if (expanded) VISIBLE else GONE
        // 常驻左栏不需要遮罩；投屏浮层展开时仍用点击收起。
        scrim.visibility = if (expanded && !column && !fixedMenu) VISIBLE else GONE
        handle.visibility = if (!expanded && !hidden) VISIBLE else GONE
        positionHandle()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 从全屏投屏切回首页时，窗口可能没有重新应用系统栏 insets。先请系统补发一次，
        // 再等底部系统栏入场动画结束后复读一次，避免首帧按整屏高度排完就定格。
        rootView.requestApplyInsets()
        post { refreshBottomInset() }
        postDelayed({ refreshBottomInset() }, BOTTOM_RECHECK_DELAY_MS)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        positionHandle()
        refreshBottomInset()
    }

    private fun travelX() = (width - dp(64) - dp(16)).coerceAtLeast(0).toFloat()
    private fun travelY() = (height - dp(64) - dp(16)).coerceAtLeast(0).toFloat()
    private fun positionHandle() {
        handle.x = dp(8) + travelX() * position.first
        handle.y = dp(8) + travelY() * position.second
    }

    private fun drag(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX; downY = event.rawY
                originX = handle.x; originY = handle.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                dragging = dragging || abs(dx) > slop || abs(dy) > slop
                if (dragging) {
                    handle.x = (originX + dx).coerceIn(dp(8).toFloat(), dp(8) + travelX())
                    handle.y = (originY + dy).coerceIn(dp(8).toFloat(), dp(8) + travelY())
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    position = (if (travelX() == 0f) 0f else (handle.x - dp(8)) / travelX()) to
                        (if (travelY() == 0f) 0f else (handle.y - dp(8)) / travelY())
                    L7FloatingNavigationPreferences.savePosition(context, position.first, position.second)
                } else if (event.actionMasked == MotionEvent.ACTION_UP) handle.performClick()
                dragging = false
            }
        }
        return true
    }
}
