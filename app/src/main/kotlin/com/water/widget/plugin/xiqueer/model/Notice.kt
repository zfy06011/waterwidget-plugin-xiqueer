package com.water.widget.plugin.xiqueer.model

/**
 * 消息通知。
 *
 * 来源：`getPushMessageListNew`
 *   {"resultSet":[{"title":"[DEMO102]示例课程C(DEMO-CLASS)的停课信息",
 *                  "createtime":"2000-01-01 09:00:00","sublx":"third",...}]}
 */
data class Notice(
    val id: String,
    val title: String,
    /** 原始时间文本，如 "2000-01-01 09:00:00" */
    val time: String? = null,
    /** 分类：third / 系统 / 学校…，以服务端为准 */
    val category: String? = null,
    val content: String? = null,
    val isRead: Boolean = false,
    /** 用于排序的时间戳，解析失败为 0 */
    val timeMillis: Long = 0L
)
