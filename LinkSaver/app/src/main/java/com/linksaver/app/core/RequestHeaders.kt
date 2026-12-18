package com.linksaver.app.core

/**
 * Per-platform request headers.
 *
 * Page requests use the user agent that was verified to return server-rendered content.
 * Media requests use an Android mobile user agent + a platform Referer, which also avoids
 * hotlink protection on the CDNs.
 */
object RequestHeaders {
    fun forWechatHtml(): Map<String, String> = mapOf(
        "User-Agent" to HttpClient.UA_DESKTOP,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Referer" to "https://mp.weixin.qq.com/"
    )

    fun forXhsHtml(): Map<String, String> = mapOf(
        "User-Agent" to HttpClient.UA_IOS,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Referer" to "https://www.xiaohongshu.com/"
    )

    fun forDouyinHtml(): Map<String, String> = mapOf(
        "User-Agent" to HttpClient.UA_IOS,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Referer" to "https://www.douyin.com/"
    )

    fun forMedia(platform: Platform): Map<String, String> = mapOf(
        "User-Agent" to HttpClient.UA_ANDROID,
        "Accept" to "*/*",
        "Referer" to when (platform) {
            Platform.WECHAT -> "https://mp.weixin.qq.com/"
            Platform.XHS -> "https://www.xiaohongshu.com/"
            Platform.DOUYIN -> "https://www.douyin.com/"
        }
    )
}
