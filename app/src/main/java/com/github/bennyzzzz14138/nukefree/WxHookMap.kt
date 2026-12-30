package com.github.bennyzzzz14138.nukefree

/**
 * 微信 8.0.81（versionCode 3240, 0x28005130 / 0x28005131）真实符号表。
 *
 * 全部类名/方法签名由官方 APK「weixin8081android3240_0x28005130_arm64.apk」
 * 的 18 个 dex 全量解析（androguard，260,318 个类）并反汇编确认。
 * R8 混淆后的短名只对该构建有效；微信升级后需要重新核对。
 */
object WxHookMap {
    const val HOST_VERSION = "8.0.81 (3240)"

    /** 主界面：长按「+」打开本地设置 */
    const val LAUNCHER_UI = "com.tencent.mm.ui.LauncherUI"
    const val LAUNCHER_ON_CREATE = "onCreate"          // (Bundle)V
    const val LAUNCHER_OPTIONS_MENU = "onCreateOptionsMenu" // (Menu)Z

    /**
     * 防撤回核心：NetSceneRevokeMsg.J(String, String, MsgInfo, String)V  [static]
     * 反汇编证据：先调 e1.H(msg) 判断 msg.getType() ∈ {1,16777265,822083633,
     * 805306417,1107296305}，再构造 type=285222674 的 "revokemsgcontent"
     * 替换消息。直接 return-void 可阻止本机原消息被撤回替换覆盖。
     */
    const val REVOKE_SCENE = "com.tencent.mm.modelsimple.e1"
    const val REVOKE_BUILD_REPLACEMENT = "J"           // static (Ljava/lang/String;Ljava/lang/String;Lcom/tencent/mm/storage/i9;Ljava/lang/String;)V
    const val REVOKE_IS_REVOKEABLE = "H"               // static (Lcom/tencent/mm/storage/i9;)Z
    const val MSG_INFO = "com.tencent.mm.storage.i9"   // 微信 8.0.81 的消息实体类
    const val REVOKE_LISTENER = "com.tencent.mm.ui.chatting.RevokeMsgListener" // c(i9)V / callback(IEvent)Z

    /** 聊天页与 Fragment */
    const val CHATTING_UI = "com.tencent.mm.ui.chatting.ChattingUI"               // onCreate(Bundle)V
    const val CHATTING_FRAGMENT = "com.tencent.mm.ui.chatting.ChattingUIFragment" // onResume/onAttach
    const val CHATTING_BUBBLE_CLICK = "com.tencent.mm.ui.chatting.viewitems.ar"   // onClick(View)V

    /** 选图页：原图勾选 */
    const val ALBUM_PREVIEW_UI = "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI" // onCreate(Bundle)V
    const val ALBUM_INIT_VIEW = "initView"

    /** 朋友圈 */
    const val SNS_TIMELINE_UI = "com.tencent.mm.plugin.sns.ui.SnsTimeLineUI"
    const val SNS_TIMELINE_IMPROVE = "com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI"

    /** 红包 / 转账（本地提醒，不自动领取） */
    const val LUCKY_MONEY_BASE_UI = "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyBaseUI"   // onSceneEnd(...)
    const val LUCKY_MONEY_PREPARE_UI = "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyPrepareUI" // onCreate / onSceneEnd

    /** 消息数据库底层（SQLite 封装，insert/update） */
    const val MSG_DB = "el5.k0"  // m/n(String,String,ContentValues) / E/F(...)
}
