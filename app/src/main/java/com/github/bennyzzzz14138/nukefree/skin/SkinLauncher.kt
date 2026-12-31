package com.github.bennyzzzz14138.nukefree.skin

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.github.bennyzzzz14138.nukefree.MenuDialogs
import java.lang.ref.WeakReference

/**
 * 浅色皮肤主界面（原生 View 翻译）：
 *  - 左侧可展开导航栏（74→186 设计稿宽度，宽度弹簧动画 + 标签延迟淡入 + 高亮条滑动）
 *  - 右侧面板标题区（kicker + 标题 + 搜索框 + 加号径向菜单）
 *  - 会话行替换（走微信真实会话数据，点击走微信原生会话点击逻辑）
 *  - 切 Tab 调用微信真实接口 MainTabUI.a(int)
 *
 * 尺寸全部使用 390 设计基准，运行时按屏宽缩放（见 [SkinTokens]）。
 */
object SkinLauncher {

    private var lastDecor: WeakReference<View>? = null
    private var activityRef: WeakReference<Activity>? = null

    private lateinit var decor: ViewGroup
    private lateinit var activity: Activity
    private lateinit var rail: FrameLayout
    private lateinit var railBody: FrameLayout
    private lateinit var header: FrameLayout
    private lateinit var navWrap: FrameLayout
    private lateinit var highlight: View
    private lateinit var toggleIcon: IconView
    private lateinit var brandLabel: TextView
    private lateinit var meWho: LinearLayout
    private lateinit var meCard: FrameLayout
    private val navItems = ArrayList<View>()
    private val labels = ArrayList<TextView>()
    private var railExpanded = false
    private var currentIdx = 0

    private lateinit var titleView: TextView
    private lateinit var kickerView: TextView
    private lateinit var searchWrap: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var plusMenu: FrameLayout
    private var plusOpen = false

    private val tabTitles = arrayOf("聊天", "通讯录", "发现", "我")
    private val tabKickers = arrayOf("WECHAT · 消息", "WECHAT · 联系人", "WECHAT · 探索", "WECHAT · 个人")

    private fun log(m: String) { }

    fun attach(act: Activity) {
        val d = act.window.decorView as? ViewGroup ?: return
        if (lastDecor?.get() === d) return
        lastDecor = WeakReference(d)
        activityRef = WeakReference(act)
        // 轮询等 MainTabUI.doOnCreate 建 ViewPager 后再加边距/圆角
        var attempt = 0
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val task = object : Runnable {
            override fun run() {
                attempt++
                val ok = runCatching { build(act, d) }.getOrDefault(false)
                if (ok) { log("skin built after $attempt attempts"); return }
                if (attempt < 30) h.postDelayed(this, 500)
            }
        }
        h.postDelayed(task, 800)
    }

    /**
     * 会话行替换（预留）：微信适配器还会做头像/点击绑定，直接替换 getView 返回值会丢点击，
     * 因此第一版先保留原生会话行，仅做侧栏与面板层皮肤；此方法留待后续用原生绑定后再启用。
     */
    @Suppress("unused")
    fun showConversationRow(position: Int, model: Any, name: String, digest: String, timeText: String, unread: Int, isGroup: Boolean, muted: Boolean): View {
        return buildRow(position, model, name, digest, timeText, unread, isGroup, muted)
    }

    // ---------------- 构建主界面 ----------------

    private fun build(act: Activity, d: ViewGroup): Boolean {
        val pagerReady = runCatching {
            val mainTab = act.javaClass.getMethod("n8").invoke(act)
            val f = mainTab.javaClass.getDeclaredField("mViewPager").apply { isAccessible = true }
            f.get(mainTab) != null
        }.getOrDefault(false)
        if (!pagerReady) return false
        activity = act
        decor = d
        val ctx = act
        val statusBar = statusBarHeight(ctx)

        val panelLeft = dp(ctx, 10f + SkinTokens.RAIL_WIDTH_COLLAPSED + 8f)
        val panelTop = statusBar + dp(ctx, 6f)
        val headerHeight = dp(ctx, 115f)

        // 取真实 MainTabUI 与 ViewPager
        val mainTab = runCatching { act.javaClass.getMethod("n8").invoke(act) }.getOrNull()
        val pager = mainTab?.let { tab ->
        runCatching {
            val f = tab.javaClass.getDeclaredField("mViewPager").apply { isAccessible = true }
            f.get(tab)
        }.recoverCatching { tab.javaClass.getField("mViewPager").get(tab) }.getOrNull()
    } as? View
        pager?.let { p ->
            val lp = p.layoutParams
            if (lp is ViewGroup.MarginLayoutParams) {
                lp.leftMargin = panelLeft
                lp.rightMargin = dp(ctx, 10f)
                lp.topMargin = panelTop + headerHeight
                lp.bottomMargin = dp(ctx, SkinTokens.APP_MARGIN_BOTTOM)
                p.layoutParams = lp
            } else if (lp != null) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                p.layoutParams = lp
            }
            p.background = SkinDrawables.round(ctx, SkinTokens.LAYER, 0f)
            p.requestLayout()
        }

        // 面板背景（圆角 26，白色）——插到最底层，避免遮挡现有内容
        val panelBg = View(ctx).apply {
            background = SkinDrawables.panelCard(ctx, SkinTokens.LAYER, SkinTokens.PANEL_RADIUS, SkinTokens.LINE)
        }
        decor.addView(panelBg, 0, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ).apply {
            leftMargin = panelLeft
            rightMargin = dp(ctx, 10f)
            topMargin = panelTop
            bottomMargin = dp(ctx, SkinTokens.APP_MARGIN_BOTTOM)
        })

        // 状态栏背景（浅色渐变）
        val statusBg = View(ctx).apply {
            background = SkinDrawables.phoneBackground(ctx)
        }
        decor.addView(statusBg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, statusBar + dp(ctx, 56f)
        ))

        // 面板标题区（先加，侧栏最后加保证在最顶层）
        header = FrameLayout(ctx).apply {
            background = topRounded(ctx, SkinTokens.LAYER, SkinTokens.PANEL_RADIUS)
        }
        decor.addView(header, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, headerHeight
        ).apply {
            leftMargin = panelLeft
            rightMargin = dp(ctx, 10f)
            topMargin = panelTop
            gravity = Gravity.TOP or Gravity.START
        })
        buildHeader(ctx)

        // 侧栏（最后 add，位于最顶层）
        rail = FrameLayout(ctx).apply {
            background = SkinDrawables.panelCard(ctx, SkinTokens.RAIL, SkinTokens.RAIL_RADIUS, SkinTokens.withAlpha(Color.BLACK, 0.06f))
            clipToOutline = true
        }
        decor.addView(rail, FrameLayout.LayoutParams(dp(ctx, SkinTokens.RAIL_WIDTH_COLLAPSED), ViewGroup.LayoutParams.MATCH_PARENT).apply {
            leftMargin = dp(ctx, SkinTokens.APP_MARGIN_H)
            topMargin = statusBar + dp(ctx, 6f)
            bottomMargin = dp(ctx, SkinTokens.APP_MARGIN_BOTTOM)
            gravity = Gravity.TOP or Gravity.START
        })

        railBody = FrameLayout(ctx)
        rail.addView(railBody, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        buildRailTop(ctx)
        buildNav(ctx)
        buildMeCard(ctx)

        // 入场动画
        applyMenuDrop()
        currentIdx = runCatching { act.javaClass.getMethod("getCurrentTabIndex").invoke(act) as? Int }.getOrNull() ?: 0
        refreshHeader(currentIdx)
        log("skin built")
        return true
    }

    private fun buildRailTop(ctx: Context) {
        val top = FrameLayout(ctx)
        railBody.addView(top, FrameLayout.LayoutParams(dp(ctx, 56f), dp(ctx, SkinTokens.RAIL_TOP_HEIGHT)).apply {
            topMargin = dp(ctx, SkinTokens.RAIL_PADDING_V)
        })

        // logo：绿色渐变圆角 + 微信气泡
        val logo = FrameLayout(ctx).apply {
            background = SkinDrawables.brandGradient().apply { cornerRadius = dp(ctx, 11f).toFloat() }
        }
        val logoIcon = IconView(ctx, IconView.Icon.CHAT, Color.WHITE, 4.2f)
        logo.addView(logoIcon, FrameLayout.LayoutParams(dp(ctx, 19f), dp(ctx, 19f)).apply { gravity = Gravity.CENTER })
        top.addView(logo, FrameLayout.LayoutParams(dp(ctx, SkinTokens.LOGO_SIZE), dp(ctx, SkinTokens.LOGO_SIZE)).apply {
            leftMargin = dp(ctx, 7f); gravity = Gravity.CENTER_VERTICAL
        })

        brandLabel = TextView(ctx).apply {
            text = "微信"
            setTextColor(SkinTokens.TXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            alpha = 0f
        }
        top.addView(brandLabel, FrameLayout.LayoutParams(dp(ctx, 70f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(ctx, 34f + 9f); gravity = Gravity.CENTER_VERTICAL
        })

        // 折叠/展开按钮
        val tog = FrameLayout(ctx).apply {
            background = SkinDrawables.round(ctx, SkinTokens.withAlpha(Color.BLACK, 0.08f), 10f)
        }
        toggleIcon = IconView(ctx, IconView.Icon.CHEVRON, SkinTokens.TXT, 4f)
        tog.addView(toggleIcon, FrameLayout.LayoutParams(dp(ctx, 15f), dp(ctx, 15f)).apply { gravity = Gravity.CENTER })
        tog.setOnClickListener { toggleRail(ctx) }
        railBody.addView(tog, FrameLayout.LayoutParams(dp(ctx, 28f), dp(ctx, 36f)).apply {
            topMargin = dp(ctx, 15f)
            gravity = Gravity.TOP or Gravity.END
        })


    }

    private fun buildNav(ctx: Context) {
        navWrap = FrameLayout(ctx)
        railBody.addView(navWrap, FrameLayout.LayoutParams(dp(ctx, 56f), dp(ctx, 4 * SkinTokens.NAV_STEP)).apply {
            topMargin = dp(ctx, SkinTokens.RAIL_PADDING_V + SkinTokens.RAIL_TOP_HEIGHT + 12f)
        })

        highlight = View(ctx).apply {
            background = SkinDrawables.round(ctx, SkinTokens.withAlpha(Color.BLACK, 0.07f), 15f)
        }
        navWrap.addView(highlight, FrameLayout.LayoutParams(dp(ctx, 56f), dp(ctx, SkinTokens.NAV_ITEM_HEIGHT)))

        val icons = arrayOf(IconView.Icon.CHAT, IconView.Icon.CONTACTS, IconView.Icon.DISCOVER, IconView.Icon.ME)
        for (i in 0 until 4) {
            val item = FrameLayout(ctx).apply { isClickable = true }
            val icon = IconView(ctx, icons[i], SkinTokens.TXT, 1.85f)
            item.addView(icon, FrameLayout.LayoutParams(dp(ctx, 22f), dp(ctx, 22f)).apply {
                leftMargin = dp(ctx, 14f); gravity = Gravity.CENTER_VERTICAL
            })
            val lbl = TextView(ctx).apply {
                text = tabTitles[i]
                setTextColor(SkinTokens.TXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
                alpha = 0f
                translationX = -dp(ctx, 8f).toFloat()
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            item.addView(lbl, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(ctx, 14f + 22f + 13f)
                rightMargin = dp(ctx, 10f)
                gravity = Gravity.CENTER_VERTICAL
            })
            labels.add(lbl)
            navItems.add(item)
            item.setOnClickListener { switchTab(i) }
            navWrap.addView(item, FrameLayout.LayoutParams(dp(ctx, 56f), dp(ctx, SkinTokens.NAV_ITEM_HEIGHT)).apply {
                topMargin = dp(ctx, i * SkinTokens.NAV_STEP)
            })
        }
    }

    private fun buildMeCard(ctx: Context) {
        val card = FrameLayout(ctx).apply {
            background = SkinDrawables.round(ctx, SkinTokens.withAlpha(Color.BLACK, 0.06f), 16f)
        }
        val av = FrameLayout(ctx).apply {
            background = SkinDrawables.avatarGradient(SkinTokens.ME_CARD_AVATAR).apply { cornerRadius = dp(ctx, 10f).toFloat() }
        }
        val initial = avatarInitial(readSelfName(ctx))
        av.addView(TextView(ctx).apply {
            text = initial
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(Typeface.DEFAULT_BOLD)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER })
        card.addView(av, FrameLayout.LayoutParams(dp(ctx, 32f), dp(ctx, 32f)).apply {
            leftMargin = dp(ctx, 8f); gravity = Gravity.CENTER_VERTICAL
        })

        meWho = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            alpha = 0f
            gravity = Gravity.CENTER_VERTICAL
        }
        meWho.addView(TextView(ctx).apply {
            text = readSelfName(ctx)
            setTextColor(SkinTokens.TXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            maxLines = 1
        })
        meWho.addView(TextView(ctx).apply {
            text = "微信号：" + readSelfWxid(ctx)
            setTextColor(SkinTokens.TXT_3)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            maxLines = 1
        })
        card.addView(meWho, LinearLayout.LayoutParams(dp(ctx, 100f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(ctx, 8f + 32f + 9f)
            gravity = Gravity.CENTER_VERTICAL
        })
        card.isClickable = true
        card.setOnClickListener { MenuDialogs.showLocalMenu(activity) }

        meCard = card
        railBody.addView(card, FrameLayout.LayoutParams(dp(ctx, 56f), dp(ctx, 52f)).apply {
            bottomMargin = dp(ctx, 11f)
            gravity = Gravity.BOTTOM or Gravity.START
        })
    }

    private fun buildHeader(ctx: Context) {
        val left = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 15f), dp(ctx, 16f), 0, 0)
        }
        kickerView = TextView(ctx).apply {
            text = tabKickers[0]
            setTextColor(SkinTokens.TXT_3)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            letterSpacing = 0.02f
        }
        left.addView(kickerView)
        titleView = TextView(ctx).apply {
            text = tabTitles[0]
            setTextColor(SkinTokens.TXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD))
            letterSpacing = -0.04f
        }
        left.addView(titleView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(ctx, 5f) })

        // 搜索框
        searchWrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 10f), 0, dp(ctx, 10f), 0)
            background = SkinDrawables.inputField(ctx)
        }
        val sIcon = IconView(ctx, IconView.Icon.SEARCH, SkinTokens.TXT_3, 3.6f)
        searchWrap.addView(sIcon, LinearLayout.LayoutParams(dp(ctx, 14f), dp(ctx, 14f)).apply { rightMargin = dp(ctx, 7f) })
        searchInput = EditText(ctx).apply {
            hint = "搜索聊天记录"
            setHintTextColor(SkinTokens.TXT_3)
            setTextColor(SkinTokens.TXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            background = null
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        searchWrap.addView(searchInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        left.addView(searchWrap, LinearLayout.LayoutParams(
            dp(ctx, 236f), dp(ctx, 33f)
        ).apply { topMargin = dp(ctx, 5f) })

        header.addView(left, FrameLayout.LayoutParams(
            dp(ctx, 236f), ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        // 左侧 15dp 内缩，匹配设计稿
        (left.layoutParams as FrameLayout.LayoutParams).leftMargin = 0

        // 加号按钮
        val plusBtn = FrameLayout(ctx).apply {
            background = SkinDrawables.round(ctx, Color.parseColor("#E5E6EB"), 17f)
        }
        val plusIcon = IconView(ctx, IconView.Icon.PLUS, SkinTokens.TXT, 4f)
        plusBtn.addView(plusIcon, FrameLayout.LayoutParams(dp(ctx, 18f), dp(ctx, 18f)).apply { gravity = Gravity.CENTER })
        header.addView(plusBtn, FrameLayout.LayoutParams(dp(ctx, 34f), dp(ctx, 34f)).apply {
            rightMargin = dp(ctx, 15f)
            topMargin = dp(ctx, 20f)
            gravity = Gravity.TOP or Gravity.END
        })
        plusBtn.setOnClickListener { togglePlusMenu(ctx) }

        plusMenu = FrameLayout(ctx).apply {
            background = SkinDrawables.round(ctx, Color.WHITE, 16f)
            visibility = View.GONE
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f
            pivotX = dp(ctx, 180f).toFloat()
            pivotY = 0f
        }
        val menuItems = arrayOf(
            Triple("发起群聊", "com.tencent.mm.ui.transmit.MMCreateChatroomUI", IconView.Icon.CHAT),
            Triple("添加朋友", "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI", IconView.Icon.CONTACTS),
            Triple("扫一扫", "com.tencent.mm.plugin.scanner.ui.BaseScanUI", IconView.Icon.SEARCH),
            Triple("收付款", "com.tencent.mm.plugin.offline.ui.WalletOfflineEntranceUI", IconView.Icon.DISCOVER)
        )
        val menuCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(ctx, 4f), 0, dp(ctx, 4f)) }
        menuItems.forEachIndexed { idx, (label, cls, icon) ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(ctx, 16f), dp(ctx, 14f), dp(ctx, 16f), dp(ctx, 14f))
            }
            row.addView(IconView(ctx, icon, SkinTokens.TXT, 1.8f), LinearLayout.LayoutParams(dp(ctx, 20f), dp(ctx, 20f)).apply { rightMargin = dp(ctx, 12f) })
            row.addView(TextView(ctx).apply {
                text = label
                setTextColor(SkinTokens.TXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            })
            row.setOnClickListener {
                closePlusMenu()
                runCatching {
                    activity.startActivity(Intent().setClassName("com.tencent.mm", cls))
                }.onFailure { log("menu action fail: $cls") }
            }
            menuCol.addView(row, LinearLayout.LayoutParams(dp(ctx, 180f), ViewGroup.LayoutParams.WRAP_CONTENT))
            if (idx != menuItems.lastIndex) {
                menuCol.addView(View(ctx).apply {
                    setBackgroundColor(SkinTokens.withAlpha(Color.BLACK, 0.08f))
                }, LinearLayout.LayoutParams(dp(ctx, 156f), dp(ctx, 1f)).apply { leftMargin = dp(ctx, 12f); rightMargin = dp(ctx, 12f) })
            }
        }
        plusMenu.addView(menuCol, FrameLayout.LayoutParams(dp(ctx, 180f), ViewGroup.LayoutParams.WRAP_CONTENT))
        header.addView(plusMenu, FrameLayout.LayoutParams(dp(ctx, 180f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(ctx, 15f)
            topMargin = dp(ctx, 20f + 34f + 10f)
            gravity = Gravity.TOP or Gravity.END
        })
    }

    // ---------------- 设置齿轮（decor 顶层，不依赖 ViewPager 就绪） ----------------

    /** 由 NukeFreeEntry 在 LauncherUI.onCreate 后轮询调用；皮肤没 build 也能点 */
    fun attachGear(act: Activity, decor: ViewGroup) {
        val TAG = "nukefree_gear"
        if (decor.findViewWithTag<View>(TAG) != null) return
        val ctx = act
        val gear = FrameLayout(ctx).apply {
            tag = TAG
            background = SkinDrawables.round(ctx, SkinTokens.withAlpha(Color.BLACK, 0.10f), 16f)
            isClickable = true
        }
        val gearIcon = IconView(ctx, IconView.Icon.SETTINGS, SkinTokens.TXT, 3.6f)
        gear.addView(gearIcon, FrameLayout.LayoutParams(dp(ctx, 20f), dp(ctx, 20f)).apply { gravity = Gravity.CENTER })
        gear.setOnClickListener { MenuDialogs.showLocalMenu(act) }
        // 左下角悬浮，避开微信底栏与侧栏区域
        decor.addView(gear, FrameLayout.LayoutParams(dp(ctx, 46f), dp(ctx, 46f)).apply {
            leftMargin = dp(ctx, 20f)
            bottomMargin = dp(ctx, 90f)
            gravity = Gravity.BOTTOM or Gravity.START
        })
        log("gear attached on decor")
    }

    // ---------------- 动画 ----------------

    private fun applyMenuDrop() {
        navWrap.translationY = -dp(activity, 20f).toFloat()
        navWrap.alpha = 0f
        navWrap.animate().translationY(0f).alpha(1f).setDuration(SkinTokens.DUR_MENU_DROP)
            .setInterpolator(PathInterpolator(SkinTokens.SPRING_OUT[0], SkinTokens.SPRING_OUT[1], SkinTokens.SPRING_OUT[2], SkinTokens.SPRING_OUT[3]))
            .start()
        navItems.forEachIndexed { i, item ->
            item.alpha = 0f
            item.translationY = dp(activity, 14f).toFloat()
            item.animate().alpha(1f).translationY(0f)
                .setStartDelay(60L + i * 60L)
                .setDuration(SkinTokens.DUR_ITEM_RISE)
                .setInterpolator(PathInterpolator(SkinTokens.SPRING_OUT[0], SkinTokens.SPRING_OUT[1], SkinTokens.SPRING_OUT[2], SkinTokens.SPRING_OUT[3]))
                .start()
        }
    }

    private fun animateHighlight(index: Int) {
        val target = dp(activity, index * SkinTokens.NAV_STEP).toFloat()
        highlight.animate().translationY(target).setDuration(SkinTokens.DUR_NAV_HIGHLIGHT)
            .setInterpolator(PathInterpolator(SkinTokens.SPRING[0], SkinTokens.SPRING[1], SkinTokens.SPRING[2], SkinTokens.SPRING[3]))
            .start()
    }

    private fun toggleRail(ctx: Context) {
        railExpanded = !railExpanded
        val targetW = dp(ctx, if (railExpanded) SkinTokens.RAIL_WIDTH_EXPANDED else SkinTokens.RAIL_WIDTH_COLLAPSED)
        val lp = rail.layoutParams as FrameLayout.LayoutParams
        val startW = lp.width
        val anim = android.animation.ValueAnimator.ofInt(startW, targetW)
        anim.duration = SkinTokens.DUR_RAIL
        anim.interpolator = PathInterpolator(SkinTokens.SPRING[0], SkinTokens.SPRING[1], SkinTokens.SPRING[2], SkinTokens.SPRING[3])
        anim.addUpdateListener { va ->
            val l = rail.layoutParams as FrameLayout.LayoutParams
            l.width = va.animatedValue as Int
            rail.layoutParams = l
            // 高亮/导航/头像卡片宽度跟随
            navItems.forEach { it.layoutParams = (it.layoutParams as FrameLayout.LayoutParams).apply { width = dp(ctx, if (railExpanded) 168f else 56f) } }
            highlight.layoutParams = (highlight.layoutParams as FrameLayout.LayoutParams).apply { width = dp(ctx, if (railExpanded) 168f else 56f) }
            meCard.layoutParams = (meCard.layoutParams as FrameLayout.LayoutParams).apply { width = dp(ctx, if (railExpanded) 168f else 56f) }
            header.layoutParams = (header.layoutParams as FrameLayout.LayoutParams).apply {
                leftMargin = dp(ctx, 18f) + (va.animatedValue as Int)
            }
        }
        anim.start()

        // 标签延迟淡入
        labels.forEachIndexed { i, lbl ->
            if (railExpanded) {
                lbl.animate().alpha(1f).translationX(0f)
                    .setStartDelay(120L + i * 35L)
                    .setDuration(300L)
                    .setInterpolator(PathInterpolator(SkinTokens.EASE[0], SkinTokens.EASE[1], SkinTokens.EASE[2], SkinTokens.EASE[3]))
                    .start()
            } else {
                lbl.animate().alpha(0f).translationX(-dp(ctx, 8f).toFloat()).setDuration(200L).start()
            }
        }
        brandLabel.animate().alpha(if (railExpanded) 1f else 0f).setStartDelay(if (railExpanded) 150L else 0L)
            .setDuration(if (railExpanded) 300L else 250L).start()
        meWho.animate().alpha(if (railExpanded) 1f else 0f).setStartDelay(if (railExpanded) 250L else 0L)
            .setDuration(250L).start()
        toggleIcon.animate().rotation(if (railExpanded) 180f else 0f).setDuration(500L)
            .setInterpolator(PathInterpolator(SkinTokens.SPRING[0], SkinTokens.SPRING[1], SkinTokens.SPRING[2], SkinTokens.SPRING[3])).start()
    }

    private fun togglePlusMenu(ctx: Context) {
        if (plusOpen) closePlusMenu() else {
            plusOpen = true
            plusMenu.visibility = View.VISIBLE
            plusMenu.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(SkinTokens.DUR_RADIAL_OPEN)
                .setInterpolator(PathInterpolator(SkinTokens.SPRING_OUT[0], SkinTokens.SPRING_OUT[1], SkinTokens.SPRING_OUT[2], SkinTokens.SPRING_OUT[3]))
                .start()
        }
    }

    private fun closePlusMenu() {
        if (!plusOpen) return
        plusOpen = false
        plusMenu.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f)
            .setDuration(SkinTokens.DUR_RADIAL_CLOSE)
            .withEndAction { plusMenu.visibility = View.GONE }.start()
    }

    // ---------------- 切 Tab ----------------

    private fun switchTab(index: Int) {
        if (index !in 0..3) return
        currentIdx = index
        animateHighlight(index)
        applyMenuDrop()
        // 标题 swap 动画
        titleView.animate().alpha(0f).translationY(dp(activity, 8f).toFloat()).setDuration(200L)
            .withEndAction {
                refreshHeader(index)
                titleView.animate().alpha(1f).translationY(0f).setDuration(400L)
                    .setInterpolator(PathInterpolator(SkinTokens.SPRING[0], SkinTokens.SPRING[1], SkinTokens.SPRING[2], SkinTokens.SPRING[3]))
                    .start()
            }.start()
        runCatching {
            val mainTab = activity.javaClass.getMethod("n8").invoke(activity)
            mainTab.javaClass.getMethod("a", Int::class.javaPrimitiveType).invoke(mainTab, index)
        }.onFailure { log("switchTab fail: ${it.message}") }
    }

    private fun refreshHeader(index: Int) {
        titleView.text = tabTitles[index]
        kickerView.text = tabKickers[index]
        // 搜索框只在聊天/通讯录显示
        searchWrap.visibility = if (index == 0 || index == 1) View.VISIBLE else View.GONE
        if (index == 0) searchInput.hint = "搜索聊天记录" else if (index == 1) searchInput.hint = "搜索联系人"
    }

    // ---------------- 会话行替换（供 SkinController 调用） ----------------

    /**
     * 替换微信会话行：从 Chain 里取 position 与 m4 模型，返回我们的行视图，
     * 点击走 LauncherUI.startChatting(username, null, false) 原生入口。
     * 换行后微信原行视图被丢弃（含其头像加载协程），无副作用。
     */
    fun replaceConversationRow(chain: Any, position: Int): android.view.View? {
        val ch = chain as io.github.libxposed.api.XposedInterface.Chain
        val model = ch.args.getOrNull(0)
        val m = model ?: return null
        fun call(name: String): Any? = runCatching {
            m.javaClass.methods.firstOrNull { it.name == name }?.invoke(m)
        }.getOrNull()
        val username = call("e1") as? String ?: return null
        val digest = call("y0") as? String ?: ""
        val unread = (call("Y0") as? Number)?.toInt() ?: 0
        val convTime = (call("w0") as? Number)?.toLong() ?: 0L
        val flag = (call("F0") as? Number)?.toLong() ?: 0L
        val isGroup = username.endsWith("@chatroom")
        val muted = (flag and 0x40L) != 0L // 常见静默位
        val name = displayName(username)
        val timeText = formatTime(convTime)
        val row = buildRow(position, model, name, digest, timeText, unread, isGroup, muted)
        row.setOnClickListener {
            runCatching {
                activity.javaClass.getMethod("startChatting",
                    String::class.java, Bundle::class.java, Boolean::class.javaPrimitiveType)
                    .invoke(activity, username, null, false)
            }
        }
        return row
    }

    private fun displayName(username: String): String = when {
        username == "filehelper" -> "文件传输助手"
        username.startsWith("gh_") -> "公众号"
        else -> username
    }

    private fun formatTime(ms: Long): String {
        if (ms <= 0) return ""
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val now = java.util.Calendar.getInstance()
        return when {
            cal.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR) ->
                String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
            else -> String.format("%d/%d", cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH))
        }
    }

    private fun buildRow(
        position: Int,
        model: Any,
        name: String,
        digest: String,
        timeText: String,
        unread: Int,
        isGroup: Boolean,
        muted: Boolean
    ): View {
        val ctx = activity
        val row = FrameLayout(ctx).apply { isClickable = true; isFocusable = true }
        val padH = dp(ctx, 8f)
        val padV = dp(ctx, 9f)
        row.setPadding(padH, padV, padH, padV)

        // 头像
        val avatar = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        val colors = SkinTokens.avatarColors(name)
        avatar.background = SkinDrawables.avatarGradient(colors).apply { cornerRadius = dp(ctx, 12f).toFloat() }
        avatar.addView(TextView(ctx).apply {
            text = avatarInitial(name)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(Typeface.DEFAULT_BOLD)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        row.addView(avatar, FrameLayout.LayoutParams(dp(ctx, 42f), dp(ctx, 42f)).apply { gravity = Gravity.CENTER_VERTICAL })

        // 未读角标
        if (unread > 0) {
            val badge = TextView(ctx).apply {
                text = if (unread > 99) "99+" else unread.toString()
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTypeface(Typeface.DEFAULT_BOLD)
                gravity = Gravity.CENTER
                background = SkinDrawables.round(ctx, SkinTokens.RED, 9f, 1.5f, SkinTokens.LAYER)
                minimumWidth = dp(ctx, 18f)
                setPadding(dp(ctx, 5f), 0, dp(ctx, 5f), 0)
            }
            avatar.addView(badge, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 18f)
            ).apply { gravity = Gravity.TOP or Gravity.END; topMargin = -dp(ctx, 4f); rightMargin = -dp(ctx, 4f) })
        }

        // 内容
        val body = FrameLayout(ctx)
        val nameRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val nameView = TextView(ctx).apply {
            text = name
            setTextColor(SkinTokens.TXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        nameRow.addView(nameView)
        if (isGroup) {
            nameRow.addView(TextView(ctx).apply {
                text = "群"
                setTextColor(SkinTokens.TXT_3)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(ctx, 4f), dp(ctx, 1f), dp(ctx, 4f), dp(ctx, 1f))
                background = SkinDrawables.round(ctx, SkinTokens.withAlpha(Color.BLACK, 0.07f), 4f)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(ctx, 6f)
            })
        }
        val timeView = TextView(ctx).apply {
            text = timeText
            setTextColor(SkinTokens.TXT_3)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
        }
        nameRow.addView(timeView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(ctx, 8f)
        })
        body.addView(nameRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val preview = TextView(ctx).apply {
            text = digest
            setTextColor(SkinTokens.TXT_2)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        body.addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(ctx, 3f)
        })

        row.addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(ctx, 42f + 10f)
            rightMargin = 0
            gravity = Gravity.CENTER_VERTICAL
        })

        // 设计稿 itemRise：opacity 0→1、translateY 14px→0、spring-out .42s（每次滚动复用不再放）
        if (row.tag != "animated") {
            row.tag = "animated"
            row.alpha = 0f
            row.translationY = dp(ctx, 14f).toFloat()
            row.animate().alpha(1f).translationY(0f)
                .setDuration(SkinTokens.DUR_ITEM_RISE)
                .setInterpolator(android.view.animation.PathInterpolator(
                    SkinTokens.SPRING_OUT[0], SkinTokens.SPRING_OUT[1],
                    SkinTokens.SPRING_OUT[2], SkinTokens.SPRING_OUT[3]))
                .start()
        }
        return row
    }

    // ---------------- 工具 ----------------

    private fun topRounded(ctx: Context, fill: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            val r = dp(ctx, radiusDp).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }

    private fun avatarInitial(name: String): String =
        if (name.isBlank()) "?" else name.substring(0, 1)

    private fun readSelfName(ctx: Context): String {
        val sp = ctx.getSharedPreferences("com.tencent.mm_preferences", Context.MODE_PRIVATE)
        val nick = sp.getString("last_login_nick_name", null)
        if (!nick.isNullOrBlank()) return nick
        return "微信"
    }

    private fun readSelfWxid(ctx: Context): String {
        val sp = ctx.getSharedPreferences("com.tencent.mm_preferences", Context.MODE_PRIVATE)
        val id = sp.getString("login_weixin_username", null)
        if (!id.isNullOrBlank()) return id
        return "unknown"
    }

    private fun statusBarHeight(ctx: Context): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(ctx, 24f)
    }

    private fun dp(ctx: Context, v: Float): Int = SkinTokens.dp(ctx, v)
}
