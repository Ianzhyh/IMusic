package com.ianmusica.android.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 评论报文解析。
 *
 * 腾讯同一字段在不同版本里会写成 `rootcommentcontent` / `content`、
 * `nick` / `nickname`，这里把两种写法都钉住。
 */
class CommentJsonTest {

    @Test
    fun `解析评论列表与总数`() {
        val json = JSONObject(
            """
            {
              "code": 0,
              "comment": {
                "commenttotal": 1234,
                "commentlist": [
                  {
                    "commentid": "c1",
                    "nick": "小明",
                    "avatarurl": "https://example.com/a.jpg",
                    "rootcommentcontent": "这歌真好听",
                    "time": 1700000000,
                    "praisenum": 42
                  }
                ]
              }
            }
            """.trimIndent()
        )

        val page = CommentJson.parseComments(json)

        assertEquals(1234, page.total)
        assertEquals(1, page.comments.size)
        val c = page.comments[0]
        assertEquals("c1", c.id)
        assertEquals("小明", c.nickname)
        assertEquals("这歌真好听", c.content)
        assertEquals(1700000000L, c.timeSeconds)
        assertEquals(42, c.likedCount)
        assertTrue(c.avatarUrl.isNotEmpty())
    }

    @Test
    fun `content 与 nickname 的另一种字段名也能解析`() {
        val json = JSONObject(
            """
            {"comment":{"commentlist":[
              {"commentid":"c2","nickname":"小红","content":"备用字段名","time":1}
            ]}}
            """.trimIndent()
        )

        val c = CommentJson.parseComments(json).comments.single()

        assertEquals("小红", c.nickname)
        assertEquals("备用字段名", c.content)
    }

    @Test
    fun `空内容评论被跳过`() {
        val json = JSONObject(
            """
            {"comment":{"commentlist":[
              {"commentid":"empty","nick":"x"},
              {"commentid":"ok","nick":"y","rootcommentcontent":"有内容"}
            ]}}
            """.trimIndent()
        )

        val comments = CommentJson.parseComments(json).comments

        assertEquals(1, comments.size)
        assertEquals("ok", comments[0].id)
    }

    @Test
    fun `缺少 comment 节点时返回空页而不是崩溃`() {
        val page = CommentJson.parseComments(JSONObject("""{"code":0}"""))
        assertTrue(page.comments.isEmpty())
        assertEquals(0, page.total)
    }

    @Test
    fun `缺少 commentlist 时返回空列表但保留总数`() {
        val page = CommentJson.parseComments(JSONObject("""{"comment":{"commenttotal":7}}"""))
        assertTrue(page.comments.isEmpty())
        assertEquals(7, page.total)
    }

    @Test
    fun `非法条目被跳过`() {
        val json = JSONObject(
            """
            {"comment":{"commentlist":[
              "not an object",
              {"commentid":"ok","nick":"y","rootcommentcontent":"内容"}
            ]}}
            """.trimIndent()
        )
        assertEquals(1, CommentJson.parseComments(json).comments.size)
    }

    // ---- 新版 musicu.fcg CommentRead 报文 ----

    @Test
    fun `解析新版 GetNewCommentList 报文含点赞状态与属地`() {
        val json = JSONObject(
            """
            {"code":0,"req_1":{"code":0,"data":{"CommentList":{"Total":410718,"Comments":[
              {"CmId":"cm1","Nick":"听众A","Avatar":"http://thirdqq.qlogo.cn/a.jpg","Content":"好听",
               "PubTime":1700000000,"PraiseNum":99,"IsPraised":1,"Location":"广东"},
              {"CmId":"cm2","Nick":"听众B","Content":"  ","PubTime":1}
            ]}}}}
            """.trimIndent()
        )

        val page = CommentJson.parseMusicuComments(json)

        assertEquals(410718, page.total)
        assertEquals(1, page.comments.size)
        val c = page.comments.single()
        assertEquals("cm1", c.id)
        assertEquals("听众A", c.nickname)
        assertEquals(99, c.likedCount)
        assertTrue(c.isLiked)
        assertEquals("广东", c.location)
        assertTrue(c.avatarUrl.startsWith("https://"))
    }

    @Test
    fun `新版报文缺少 data 时返回空页`() {
        val page = CommentJson.parseMusicuComments(JSONObject("""{"req_1":{"code":1000}}"""))
        assertTrue(page.comments.isEmpty())
        assertEquals(0, page.total)
    }

    // ---- 数字歌曲 ID（评论接口的 topid）----

    @Test
    fun `从单曲详情报文取数字 ID`() {
        val json = JSONObject("""{"code":0,"data":[{"id":123456,"mid":"001Qu4I30eVFYb"}]}""")
        assertEquals("123456", CommentJson.parseNumericSongId(json))
    }

    @Test
    fun `id 缺失时回退到 songid 字符串`() {
        val json = JSONObject("""{"data":[{"songid":"789"}]}""")
        assertEquals("789", CommentJson.parseNumericSongId(json))
    }

    @Test
    fun `非数字 ID 视为拿不到`() {
        val json = JSONObject("""{"data":[{"id":0,"songid":"001Qu4I30eVFYb"}]}""")
        assertEquals(null, CommentJson.parseNumericSongId(json))
    }

    @Test
    fun `data 为空或缺失时返回 null`() {
        assertEquals(null, CommentJson.parseNumericSongId(JSONObject("{}")))
        assertEquals(null, CommentJson.parseNumericSongId(JSONObject("""{"data":[]}""")))
    }

    // ---- 楼中楼回复字段 ----

    @Test
    fun `解析主评论的回复数与预览回复`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"CommentList":{"Total":1,"Comments":[
              {"CmId":"p1","Nick":"楼主","Content":"主评论","PubTime":1700000000,"PraiseNum":5,
               "ReplyCnt":2,
               "Replies":[
                 {"CmId":"r1","Nick":"甲","Content":"第一条回复","PubTime":1700000100},
                 {"CmId":"r2","Nick":"乙","Content":"第二条回复","PubTime":1700000200}
               ]}
            ]}}}}
            """.trimIndent()
        )

        val c = CommentJson.parseMusicuComments(json).comments.single()

        assertEquals(2, c.replyCount)
        assertEquals(2, c.previewReplies.size)
        assertEquals("第一条回复", c.previewReplies.first().content)
        assertTrue("有回复时必须能展开", c.hasReplies)
    }

    @Test
    fun `回复数缺失时用预览条数兜底`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"CommentList":{"Total":1,"Comments":[
              {"CmId":"p1","Nick":"楼主","Content":"主评论","Replies":[{"CmId":"r1","Nick":"甲","Content":"回复"}]}
            ]}}}}
            """.trimIndent()
        )

        assertEquals(1, CommentJson.parseMusicuComments(json).comments.single().replyCount)
    }

    @Test
    fun `没有回复时 hasReplies 为 false`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"CommentList":{"Total":1,"Comments":[
              {"CmId":"p1","Nick":"楼主","Content":"主评论"}
            ]}}}}
            """.trimIndent()
        )

        assertTrue(!CommentJson.parseMusicuComments(json).comments.single().hasReplies)
    }

    @Test
    fun `解析楼中楼回复列表`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"CommentList":{"Total":2,"Comments":[
              {"CmId":"r1","Nick":"甲","Content":"回复一","PubTime":1700000100,"RepliedNick":"楼主"},
              {"CmId":"r2","Nick":"乙","Content":"回复二","PubTime":1700000200}
            ]}}}}
            """.trimIndent()
        )

        val page = CommentJson.parseMusicuReplies(json)

        assertEquals(2, page.comments.size)
        assertEquals(2, page.total)
        assertEquals("楼主", page.comments.first().replyToNickname)
    }

    @Test
    fun `楼中楼解析兼容裸 List 层级`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"List":[
              {"CmId":"r1","Nick":"甲","Content":"回复"}
            ]}}}
            """.trimIndent()
        )

        assertEquals(1, CommentJson.parseMusicuReplies(json).comments.size)
    }

    @Test
    fun `评论正文中的字面转义换行符被正确还原为真实换行`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"TotalCmNum":100,"CommentList":{"Total":0,"Comments":[
              {"CmId":"c_nl","Nick":"诗人","Avatar":"//pic6.y.qq.com/a.jpg",
               "Content":"第一行\\n第二行\\r\\n第三行\uFFFC","PubTime":1700000000,"PraiseNum":3}
            ]}}}}
            """.trimIndent()
        )

        val page = CommentJson.parseMusicuComments(json)
        assertEquals(100, page.total)
        val c = page.comments.single()
        assertEquals("第一行\n第二行\n第三行", c.content)
        assertEquals("https://pic6.y.qq.com/a.jpg", c.avatarUrl)
    }

    @Test
    fun `纯表情贴图回复不因 Content 为空而被丢弃且解析头像与 RepliedComments`() {
        val json = JSONObject(
            """
            {"social":{"code":0,"data":{"CommentList":{"Total":2,"HasMore":1,"Comments":[
              {"CmId":"r_emo","Nick":"表情王","HeadUrl":"http://pic6.y.qq.com/avatar/1.jpg",
               "Content":"","EmoPic":"https://y.qq.com/music/common/upload/t_comment_emo/6937954.png",
               "PubTime":1700000100,"SeqNo":"seq-1","RankScore":"7",
               "RepliedComments":[{"Nick":"小明","Content":"原句\\n换行"}]}
            ]}}}}
            """.trimIndent()
        )

        val page = CommentJson.parseMusicuReplies(json, "social")
        assertEquals(1, page.comments.size)
        val r = page.comments.single()
        assertEquals("https://pic6.y.qq.com/avatar/1.jpg", r.avatarUrl)
        assertEquals("https://y.qq.com/music/common/upload/t_comment_emo/6937954.png", r.emojiPicUrl)
        assertEquals("小明", r.replyToNickname)
        assertEquals("原句\n换行", r.repliedContent)
        assertEquals("seq-1|7", page.nextCursor)
        assertTrue(page.hasMore)
    }

    @Test
    fun `解析 IsSelf 标记与 ParentComment 回复对象昵称兜底`() {
        val json = JSONObject(
            """
            {"req_1":{"code":0,"data":{"CommentList":{"Total":1,"Comments":[
              {"CmId":"cm_self","Nick":"Ian","Content":"我的评论","PubTime":1700000300,"IsSelf":1,
               "ParentComment":{"Nick":"楼主大人"}}
            ]}}}}
            """.trimIndent()
        )
        val c = CommentJson.parseMusicuComments(json).comments.single()
        assertTrue(c.isSelf)
        assertEquals("楼主大人", c.replyToNickname)
    }
}
