package com.linksaver.app.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline regression tests with synthetic HTML fixtures that mirror the structures the three
 * platforms returned during live reconnaissance. They do not touch the network.
 */
class OfflineParsersTest {

    // ---------------------------------------------------------------- LinkExtractor

    @Test
    fun extractsDouyinLinkFromShareCopy() {
        val text = "7.89 复制打开抖音，看看【某某的作品】 https://v.douyin.com/nWzAJk8H0-E/ 09/12"
        val link = LinkExtractor.find(text)
        assertNotNull(link)
        assertEquals(Platform.DOUYIN, link!!.platform)
        assertEquals("https://v.douyin.com/nWzAJk8H0-E/", link.url)
    }

    @Test
    fun extractsXhsLinkAndTrimsChinesePunctuation() {
        val text = "79 【测试标题】 http://xhslink.com/a/AbCd123，复制本条信息，打开【小红书】App查看精彩内容！"
        val link = LinkExtractor.find(text)
        assertNotNull(link)
        assertEquals(Platform.XHS, link!!.platform)
        assertEquals("https://xhslink.com/a/AbCd123", link.url)
    }

    @Test
    fun extractsWechatLinkWrappedInMarkdown() {
        val text = "看看这篇 [文章](https://mp.weixin.qq.com/s/GlNS_Lzf6pacqqNCGGXD4A?from=timeline)。"
        val link = LinkExtractor.find(text)
        assertNotNull(link)
        assertEquals(Platform.WECHAT, link!!.platform)
        assertEquals("https://mp.weixin.qq.com/s/GlNS_Lzf6pacqqNCGGXD4A?from=timeline", link.url)
    }

    @Test
    fun acceptsBareHostWithoutScheme() {
        val link = LinkExtractor.find("v.douyin.com/abc123/ 好看")
        assertNotNull(link)
        assertEquals(Platform.DOUYIN, link!!.platform)
        assertEquals("https://v.douyin.com/abc123/", link.url)
    }

    @Test
    fun findsAllSupportedLinksDeduplicatedInOrder() {
        val text = "A https://mp.weixin.qq.com/s/one 和 https://xhslink.com/a/two " +
            "以及 https://mp.weixin.qq.com/s/one 最后 https://www.xiaohongshu.com/explore/68d66bf6000000000e00dd56"
        val links = LinkExtractor.findAll(text)
        assertEquals(listOf(Platform.WECHAT, Platform.XHS, Platform.XHS), links.map { it.platform })
        assertEquals("https://mp.weixin.qq.com/s/one", links[0].url)
        assertEquals("https://xhslink.com/a/two", links[1].url)
        assertTrue(links[2].url.endsWith("/explore/68d66bf6000000000e00dd56"))
    }

    @Test
    fun ignoresUnsupportedLinks() {
        assertNull(LinkExtractor.find("https://example.com/s/abc 和 https://www.baidu.com"))
        assertNull(LinkExtractor.find("没有链接的一段分享文案"))
        assertFalse(LinkExtractor.hasSupportedLink("not a link"))
        assertNotNull(LinkExtractor.find("https://www.iesdouyin.com/share/video/7480659754788900122/"))
    }

    // ---------------------------------------------------------------- HtmlUtil

    @Test
    fun normalizesEscapedAndCleartextUrlsToHttps() {
        assertEquals(
            "https://mmbiz.qpic.cn/a?wx_fmt=png&from=appmsg",
            HtmlUtil.normalizeUrl("http://mmbiz.qpic.cn/a?wx_fmt=png&amp;from=appmsg")
        )
        assertEquals(
            "https://mpvideo.qpic.cn/0bc3test.f10002.mp4?dis_k=1&dis_t=123",
            HtmlUtil.normalizeUrl("http://mpvideo.qpic.cn/0bc3test.f10002.mp4?dis_k=1\\x26amp;dis_t=123")
        )
        assertNull(HtmlUtil.normalizeUrl("javascript:alert(1)"))
        assertNull(HtmlUtil.normalizeUrl("data:image/png;base64,AAAA"))
    }

    @Test
    fun jsToJsonReplacesBareUndefined() {
        val json = JSONObject(HtmlUtil.jsToJson("""{"a": undefined, "b": "x", "c": 1}"""))
        assertTrue(json.isNull("a"))
        assertEquals("x", json.getString("b"))
    }

    // ---------------------------------------------------------------- WeChat

    @Test
    fun parsesWechatImagesAndBestVideoQuality() {
        val html = """
            <html><head><meta property="og:title" content="离线测试文章"></head><body>
            <a id="js_name">测试公众号</a>
            <div id="js_content" class="rich_media_content">
              <p><img data-src="https://mmbiz.qpic.cn/sz_mmbiz_png/abc123/640?wx_fmt=png&amp;from=appmsg" data-type="png" data-w="1080"></p>
              <p><img src="https://mmbiz.qpic.cn/sz_mmbiz_png/abc123/640?wx_fmt=png&amp;from=appmsg"></p>
              <iframe class="video_iframe rich_pages" data-src="https://mp.weixin.qq.com/mp/readtemplate?t=pages/video_player_tmpl&amp;action=mpvideo&amp;auto=0&amp;vid=wxv_test" data-mpvid="wxv_test" data-cover="http%3A%2F%2Fmmbiz.qpic.cn%2Fsz_mmbiz_jpg%2Fcover%2F0%3Fwx_fmt%3Djpeg"></iframe>
            </div>
            <script>
            var videoList = [
            {"filesize":"944501","duration_ms":"57000","url":"https://mpvideo.qpic.cn/0bc3test.f10004.mp4?dis_k=abc\x26amp;dis_t=123"},
            {"filesize":"3353661","duration_ms":"57000","url":"https://mpvideo.qpic.cn/0bc3test.f10002.mp4?dis_k=abc\x26amp;dis_t=123"}
            ];
            </script></body></html>
        """.trimIndent()

        val media = WechatParser.parseHtml(html, "https://mp.weixin.qq.com/s/test")
        assertEquals(Platform.WECHAT, media.platform)
        assertEquals("离线测试文章", media.title)
        assertEquals("测试公众号", media.author)
        assertEquals(2, media.items.size)

        val image = media.items[0]
        assertEquals(MediaType.IMAGE, image.type)
        assertEquals("https://mmbiz.qpic.cn/sz_mmbiz_png/abc123/640?wx_fmt=png&from=appmsg", image.url)
        assertEquals("png", image.extension)
        assertEquals(1080, image.width)
        assertEquals(image.url, image.thumbnailUrl)

        val video = media.items[1]
        assertEquals(MediaType.VIDEO, video.type)
        assertEquals("https://mpvideo.qpic.cn/0bc3test.f10002.mp4?dis_k=abc&dis_t=123", video.url)
        assertEquals(3353661L, video.sizeBytes)
        assertEquals(57000L, video.durationMs)
        assertEquals("超清", video.qualityLabel)
        assertEquals("https://mmbiz.qpic.cn/sz_mmbiz_jpg/cover/0?wx_fmt=jpeg", video.thumbnailUrl)
        assertTrue(media.warnings.isEmpty())
    }

    @Test
    fun wechatRejectsArticleWithoutMedia() {
        val error = assertThrows(ParseException::class.java) {
            WechatParser.parseHtml("<html><body><p>纯文字</p></body></html>", "https://mp.weixin.qq.com/s/x")
        }
        assertTrue(error.message!!.contains("未在文章中提取到"))
    }

    // ---------------------------------------------------------------- Xiaohongshu

    @Test
    fun parsesXhsImageNoteWithThumbnails() {
        val json = """
            {"noteData":{"data":{"noteData":{"noteId":"68d66bf6000000000e00dd56","type":"normal",
            "title":"离线测试图片笔记","desc":"描述","user":{"nickName":"测试作者"},
            "imageList":[
              {"width":1242,"height":1656,"livePhoto":false,"infoList":[
                {"imageScene":"H5_DTL","url":"http://sns-webpic-qc.xhscdn.com/detail.jpg"},
                {"imageScene":"H5_PRV","url":"https://sns-webpic-qc.xhscdn.com/thumb.jpg"}]},
              {"width":1000,"height":2000,"infoList":[
                {"imageScene":"H5_DTL","url":"https://sns-webpic-qc.xhscdn.com/detail2.png"}]}
            ]}}}}
        """.trimIndent()
        val html = "<html><script>window.__INITIAL_STATE__=$json</script></html>"

        val media = XhsParser.parseHtml(html, "https://www.xiaohongshu.com/discovery/item/68d66bf6000000000e00dd56")
        assertEquals(Platform.XHS, media.platform)
        assertEquals("离线测试图片笔记", media.title)
        assertEquals("测试作者", media.author)
        assertEquals(2, media.items.size)
        assertTrue(media.items.all { it.type == MediaType.IMAGE })
        assertEquals("https://sns-webpic-qc.xhscdn.com/detail.jpg", media.items[0].url)
        assertEquals("https://sns-webpic-qc.xhscdn.com/thumb.jpg", media.items[0].thumbnailUrl)
        assertEquals(1242, media.items[0].width)
        assertEquals("jpg", media.items[0].extension)
        assertEquals("https://sns-webpic-qc.xhscdn.com/detail2.png", media.items[1].url)
        assertEquals("https://sns-webpic-qc.xhscdn.com/detail2.png", media.items[1].thumbnailUrl)
        assertEquals("png", media.items[1].extension)
        assertTrue(media.warnings.isEmpty())
    }

    @Test
    fun parsesXhsVideoNoteAndPrefersH264BestStream() {
        val json = """
            {"noteData":{"data":{"noteData":{"noteId":"68fa27b0000000000503baf6","type":"video",
            "title":"离线测试视频笔记","desc":"","user":{"nickName":"视频作者"},
            "imageList":[{"width":1080,"height":1440,"infoList":[
              {"imageScene":"H5_PRV","url":"http://sns-webpic-qc.xhscdn.com/cover.jpg"}]}],
            "video":{"media":{"stream":{"h264":[
              {"masterUrl":"https://sns-video-hw.xhscdn.com/low.mp4","backupUrls":["http://sns-video-hw.xhscdn.com/low-backup.mp4"],"size":1000,"width":720,"height":1280,"duration":15000,"streamDesc":"标清"},
              {"masterUrl":"http://sns-video-hw.xhscdn.com/high.mp4","backupUrls":[],"size":3981479,"width":1280,"height":720,"duration":15000,"streamDesc":"高清"}
            ]}}}}}}}
        """.trimIndent()
        val html = "<html><script>window.__INITIAL_STATE__=$json</script></html>"

        val media = XhsParser.parseHtml(html, "https://www.xiaohongshu.com/discovery/item/68fa27b0000000000503baf6")
        assertEquals(Platform.XHS, media.platform)
        assertEquals(1, media.items.size)
        val video = media.items[0]
        assertEquals(MediaType.VIDEO, video.type)
        assertEquals("https://sns-video-hw.xhscdn.com/high.mp4", video.url)
        assertEquals(3981479L, video.sizeBytes)
        assertEquals(1280, video.width)
        assertEquals(720, video.height)
        assertEquals(15000L, video.durationMs)
        assertEquals("高清", video.qualityLabel)
        assertEquals("https://sns-webpic-qc.xhscdn.com/cover.jpg", video.thumbnailUrl)
        assertEquals("mp4", video.extension)
    }

    @Test
    fun xhsRejectsUserProfileLink() {
        val error = assertThrows(ParseException::class.java) {
            XhsParser.parseHtml("<html></html>", "https://www.xiaohongshu.com/user/profile/abc")
        }
        assertTrue(error.message!!.contains("用户主页"))
    }

    // ---------------------------------------------------------------- Douyin

    @Test
    fun parsesDouyinVideoSsrPayload() {
        val json = """
            {"loaderData":{"video_(id)/page":{"videoInfoRes":{"item_list":[{
              "aweme_id":"7480659754788900122","desc":"离线测试抖音视频",
              "author":{"nickname":"抖音作者"},
              "video":{"width":1920,"height":1080,"duration":15000,
                "play_addr":{"uri":"v0d00fg10000test","url_list":["http://aweme.snssdk.com/aweme/v1/playwm/?video_id=v0d00fg10000test&ratio=720p&line=0"]},
                "cover":{"url_list":["http://p3.douyinpic.com/cover.jpeg"]}}
            }]}}}}
        """.trimIndent()
        val html = "<html><script>window._ROUTER_DATA = $json</script></html>"

        val media = DouyinParser.parseHtml(html, "https://www.iesdouyin.com/share/video/7480659754788900122/")
        assertEquals(Platform.DOUYIN, media.platform)
        assertEquals("离线测试抖音视频", media.title)
        assertEquals("抖音作者", media.author)
        assertEquals(1, media.items.size)
        val video = media.items[0]
        assertEquals(MediaType.VIDEO, video.type)
        assertEquals(
            "https://aweme.snssdk.com/aweme/v1/play/?video_id=v0d00fg10000test&ratio=720p&line=0",
            video.url
        )
        assertFalse(video.url.contains("playwm"))
        assertEquals("https://p3.douyinpic.com/cover.jpeg", video.thumbnailUrl)
        assertEquals(1920, video.width)
        assertEquals(1080, video.height)
        assertEquals(15000L, video.durationMs)
        assertEquals("mp4", video.extension)
    }

    @Test
    fun parsesDouyinImagePost() {
        val json = """
            {"loaderData":{"note_(id)/page":{"noteInfoRes":{"item_list":[{
              "aweme_id":"7480659754788900122","desc":"离线测试抖音图文",
              "author":{"nickname":"图文作者"},
              "images":[
                {"url_list":["http://p3.douyinpic.com/img1.webp","https://p3.douyinpic.com/img1-backup.webp"],"width":1080,"height":1440},
                {"url_list":["https://p3.douyinpic.com/img2.jpeg"],"width":720,"height":1280}
              ]
            }]}}}}
        """.trimIndent()
        val html = "<html><script>window._ROUTER_DATA = $json</script></html>"

        val media = DouyinParser.parseHtml(html, "https://www.iesdouyin.com/share/note/7480659754788900122/")
        assertEquals(Platform.DOUYIN, media.platform)
        assertEquals(2, media.items.size)
        assertTrue(media.items.all { it.type == MediaType.IMAGE })
        assertEquals("https://p3.douyinpic.com/img1.webp", media.items[0].url)
        assertEquals(listOf("https://p3.douyinpic.com/img1-backup.webp"), media.items[0].backupUrls)
        assertEquals("https://p3.douyinpic.com/img2.jpeg", media.items[1].url)
        assertEquals(720, media.items[1].width)
    }

    @Test
    fun douyinRejectsPageWithoutSsrPayload() {
        val error = assertThrows(ParseException::class.java) {
            DouyinParser.parseHtml("<html><body>请完成安全验证</body></html>", "https://www.douyin.com/video/7480659754788900122")
        }
        assertTrue(error.message!!.isNotBlank())
    }
}
