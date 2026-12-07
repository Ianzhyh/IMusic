package com.ianmusica.android.network

import com.ianmusica.android.domain.CommentVerifyRequiredException
import io.mockk.mockk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 评论真实发布（`CommentWriteServer.AddComment`）严格校验单测：
 * 防止服务端返回 `code=0` 但内部 `SubCode!=0` / 缺 `AddedCmId` / 需 `VerifyUrl` 时误报成功。
 */
class CommentProtocolWriteValidationTest {

    private val protocol = CommentProtocol(
        transport = mockk(relaxed = true),
        jsonParser = mockk(relaxed = true),
    )

    @Test
    fun `code 与 SubCode 均为 0 且拿到 AddedCmId 时判定为真实发布成功`() {
        val root = JSONObject(
            """
            {"code":0,"social":{"code":0,"data":{"SubCode":0,"AddedCmId":"1!real_cm_id","Msg":""}}}
            """.trimIndent()
        )

        val result = protocol.parseAddCommentResult(root, "好听")

        assertTrue(result.isSuccess)
        assertEquals("1!real_cm_id", result.getOrThrow().id)
        assertEquals("好听", result.getOrThrow().content)
    }

    @Test
    fun `outer code 为 0 但 SubCode 非 0 时必须失败而不能伪造本地成功`() {
        val root = JSONObject(
            """
            {"code":0,"social":{"code":0,"data":{"SubCode":1000,"AddedCmId":"","Msg":"需要登录"}}}
            """.trimIndent()
        )

        val result = protocol.parseAddCommentResult(root, "好听")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("登录") == true)
    }

    @Test
    fun `outer code 为 0 且 SubCode 为 0 但缺失 AddedCmId 时拒绝假成功`() {
        val root = JSONObject(
            """
            {"code":0,"social":{"code":0,"data":{"SubCode":0,"AddedCmId":""}}}
            """.trimIndent()
        )

        val result = protocol.parseAddCommentResult(root, "好听")

        assertTrue(result.isFailure)
    }

    @Test
    fun `服务端下发 VerifyUrl 时返回 CommentVerifyRequiredException`() {
        val root = JSONObject(
            """
            {"code":0,"social":{"code":0,"data":{"SubCode":20276,"VerifyUrl":"http://c.y.qq.com/r/verify"}}}
            """.trimIndent()
        )

        val result = protocol.parseAddCommentResult(root, "好听")

        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull() as? CommentVerifyRequiredException
        assertEquals("https://c.y.qq.com/r/verify", ex?.verifyUrl)
    }

    @Test
    fun `DelComment 返回 code=0 且 SubCode=0 时判定删除成功，SubCode 非 0 时失败`() {
        val ok = protocol.parseDeleteCommentResult(
            JSONObject("""{"code":0,"social":{"code":0,"data":{"SubCode":0}}}""")
        )
        assertTrue(ok.isSuccess)

        val fail = protocol.parseDeleteCommentResult(
            JSONObject("""{"code":0,"social":{"code":0,"data":{"SubCode":20299,"Msg":"无权删除"}}}""")
        )
        assertTrue(fail.isFailure)
        assertTrue(fail.exceptionOrNull()?.message?.contains("无权删除") == true)

        val authFail = protocol.parseDeleteCommentResult(
            JSONObject("""{"code":0,"social":{"code":0,"data":{"SubCode":1000,"Msg":"need login"}}}""")
        )
        assertTrue(authFail.isFailure)
        assertTrue(authFail.exceptionOrNull()?.message?.contains("登录状态已失效") == true)
    }
}
