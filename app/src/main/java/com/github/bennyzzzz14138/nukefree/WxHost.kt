package com.github.bennyzzzz14138.nukefree

import android.content.Context

/** 宿主进程共享的运行时引用（微信 Application 上下文等）。 */
object WxHost {
    @Volatile
    var context: Context? = null
}
