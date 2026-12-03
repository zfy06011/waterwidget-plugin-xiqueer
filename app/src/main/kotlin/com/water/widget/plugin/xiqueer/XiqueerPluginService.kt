package com.water.widget.plugin.xiqueer

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.water.widget.plugin.IPluginService

/**
 * V1 插件服务。
 *
 * 宿主通过 ACTION_PLUGIN 绑定本服务，调用 [IPluginService.fetchCards] 取首页卡片。
 *
 * 协议约束（来自宿主 PluginContract）：
 *   1. protocolVersion 必须是宿主认识的版本；当前宿主支持 v1 与「v1 + importSelectedFile」。
 *   2. v1 方法的事务顺序绝不可变更，新方法只能追加到末尾。
 *   3. 响应必须是 {"cards":[{id,title,body}, ...]}，最多 20 张卡，总长 ≤ 64KB。
 *   4. 卡片渲染只读 id / title / body 三个字段，其余字段会被忽略。
 *
 * 因此本插件「不」往卡片里塞 pageId 之类的扩展字段 —— 宿主不会读它。
 * 页面跳转由宿主另行发起 Intent 完成（见 XiqueerActivity 的 action 约定）。
 */
class XiqueerPluginService : Service() {

    private val binder = object : IPluginService.Stub() {

        override fun protocolVersion(): Int = PROTOCOL_VERSION

        /**
         * 返回首页卡片。
         *
         * 注意：本方法运行在 Binder 线程，且有严格超时。
         * 绝不能在这里做网络请求 —— 只读本地缓存/内存状态。
         */
        override fun fetchCards(requestJson: String?): String =
            CardProvider(this@XiqueerPluginService).buildCards()

        /**
         * 文件导入能力。
         *
         * 本插件当前不需要宿主转交文件，因此显式不支持。
         * 声明 PROTOCOL_VERSION=1 时宿主不会调用它；
         * 若将来需要（例如导入校历 ics），再提升协议版本并实现。
         */
        override fun importSelectedFile(data: ByteArray?, mimeType: String?): String =
            throw UnsupportedOperationException("xiqueer 插件不接受外部文件")
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private companion object {
        /** 与宿主 PluginContract.VERSION 对齐 */
        const val PROTOCOL_VERSION = 1
    }
}
