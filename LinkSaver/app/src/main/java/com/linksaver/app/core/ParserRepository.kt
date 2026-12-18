package com.linksaver.app.core

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Entry point shared by the ViewModel and unit tests: share text in, media list out. */
object ParserRepository {
    fun parse(text: String): ParsedMedia {
        val link = LinkExtractor.find(text)
            ?: throw ParseException("没有找到微信公众号、小红书或抖音链接，请粘贴包含分享链接的完整文案。")
        return when (link.platform) {
            Platform.WECHAT -> WechatParser.parse(link.url)
            Platform.XHS -> XhsParser.parse(link.url)
            Platform.DOUYIN -> DouyinParser.parse(link.url)
        }
    }

    fun findLink(text: String): LinkInfo? = LinkExtractor.find(text)

    /** Maps exceptions to short messages suitable for the UI. */
    fun friendlyMessage(error: Throwable): String {
        return when (error) {
            is ParseException -> error.message ?: "解析失败"
            is HttpStatusException -> when (error.status) {
                403 -> "平台拒绝了请求（HTTP 403），分享链接可能已过期或触发了访问限制。"
                404 -> "页面不存在（HTTP 404），分享链接可能已失效。"
                429 -> "请求过于频繁（HTTP 429），请稍后重试。"
                else -> "页面请求失败（HTTP ${error.status}），请稍后重试。"
            }
            is UnknownHostException -> "网络连接失败，请检查网络后重试。"
            is SocketTimeoutException -> "请求超时，请检查网络后重试。"
            is ConnectException -> "无法连接服务器，请检查网络后重试。"
            is IOException -> "网络请求失败：${error.message ?: "请稍后重试"}"
            else -> "解析失败：${error.message ?: error.javaClass.simpleName}"
        }
    }
}
