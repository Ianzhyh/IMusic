package com.ianmusica.android.network

import android.util.Log
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * QQ 音乐官方客户端扫码 / 直接跳转授权 MQTT 5 通道（`wss://mu.y.qq.com/ws/handshake`）：
 * - 订阅 `management.qrcode_login/<qrcodeId>` 主题；
 * - 用户在手机 QQ 音乐 App 内确认登录后，服务端实时推送 `type=cookies`，
 *   直接返回 `qqmusic_uin` 与 `qqmusic_key`，全程无需内嵌网页或手输密码。
 */
internal object QQMusicQrAuthorization {
    private const val TAG = "QQMusicQrAuth"
    private const val QQ_MQTT_HOST = "mu.y.qq.com"
    private const val QQ_MQTT_PATH = "ws/handshake"
    private const val QR_TIMEOUT_MS = 180_000L
    private const val HANDSHAKE_TIMEOUT_MS = 20_000L
    private const val KEEP_ALIVE_SECONDS = 45
    private const val MAX_PACKET_BYTES = 16 * 1024
    private const val MAX_REDIRECTS = 3
    private const val SUBSCRIPTION_ID = 1

    private val qrcodeIdPattern = Regex("[A-Za-z0-9_.-]{1,256}")
    private val brokerReferencePattern = Regex("[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?:[0-9]{1,5}")
    private val musicIdPattern = Regex("[1-9][0-9]{0,19}")
    private val mqttPing = "c000".decodeHex()

    private val wsClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    sealed interface AuthResult {
        data class Success(val musicId: String, val musicKey: String) : AuthResult
        data object Canceled : AuthResult
        data object Timeout : AuthResult
        data class Failed(val reason: String) : AuthResult
    }

    suspend fun authorize(
        qrcodeId: String,
        onReady: () -> Unit = {},
        onScanned: () -> Unit = {},
    ): AuthResult {
        if (!qrcodeIdPattern.matches(qrcodeId)) {
            return AuthResult.Failed("二维码标识无效")
        }
        val clientId = "${System.currentTimeMillis()}${Random.nextInt(1000, 10000)}"
        val topic = "management.qrcode_login/$qrcodeId"

        return withTimeoutOrNull(QR_TIMEOUT_MS) {
            var reconnectAttempt = 0
            while (reconnectAttempt < 25) {
                val visited = mutableSetOf<String>()
                var node: String? = null
                var finalOutcome: AuthResult? = null
                repeat(MAX_REDIRECTS + 1) {
                    when (val outcome = authorizeOnBroker(clientId, qrcodeId, topic, node, onReady, onScanned)) {
                        is BrokerOutcome.Done -> {
                            finalOutcome = outcome.result
                            return@repeat
                        }
                        is BrokerOutcome.Redirect -> {
                            node = outcome.node
                            if (!visited.add(outcome.node)) {
                                finalOutcome = AuthResult.Failed("授权服务重定向循环")
                                return@repeat
                            }
                        }
                    }
                }
                when (val res = finalOutcome) {
                    is AuthResult.Success,
                    AuthResult.Canceled,
                    AuthResult.Timeout -> return@withTimeoutOrNull res
                    is AuthResult.Failed -> {
                        // 用户跳转至 QQ 音乐客户端授权期间，国产 Android ROM 可能暂停/断开后台 WebSocket；
                        // 服务端会在 topic 上保留 cookies 终态事件，因此断线后自动重连直到收到结果或超时。
                        if (res.reason == "授权登录失败") return@withTimeoutOrNull res
                        reconnectAttempt++
                        Log.i(TAG, "MQTT disconnected (${res.reason}), reconnecting #$reconnectAttempt...")
                        delay(1200L)
                    }
                    null -> {
                        reconnectAttempt++
                        delay(1200L)
                    }
                }
            }
            AuthResult.Failed("授权通道连接中断，请刷新重试")
        } ?: AuthResult.Timeout
    }

    private sealed interface BrokerOutcome {
        data class Redirect(val node: String) : BrokerOutcome
        data class Done(val result: AuthResult) : BrokerOutcome
    }

    private suspend fun authorizeOnBroker(
        clientId: String,
        qrcodeId: String,
        topic: String,
        node: String?,
        onReady: () -> Unit,
        onScanned: () -> Unit,
    ): BrokerOutcome {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host(QQ_MQTT_HOST)
            .addPathSegments(QQ_MQTT_PATH)
            .apply { node?.let(::addPathSegment) }
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Sec-WebSocket-Protocol", "mqtt")
            .header("Origin", "https://y.qq.com")
            .header("Referer", "https://y.qq.com/")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            .build()

        val messages = Channel<ByteString>(8)
        val socket = wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!response.header("Sec-WebSocket-Protocol").equals("mqtt", ignoreCase = true)) {
                    messages.close(IllegalStateException("协议握手失败"))
                    webSocket.cancel()
                } else if (!webSocket.send(connectPacket(clientId, qrcodeId))) {
                    messages.close(IllegalStateException("发送握手包失败"))
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size !in 1..MAX_PACKET_BYTES || messages.trySend(bytes).isFailure) {
                    messages.close(IllegalStateException("消息包超出限制"))
                    webSocket.cancel()
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                messages.close(IllegalStateException("收到非二进制报文"))
                webSocket.cancel()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                messages.close(IllegalStateException("通道已关闭 ($code)"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "MQTT WebSocket failure", t)
                messages.close(t)
            }
        })

        return try {
            val incoming = MqttPacketStream(messages)
            val ack = withTimeoutOrNull(HANDSHAKE_TIMEOUT_MS) { incoming.read() }
                ?: return BrokerOutcome.Done(AuthResult.Timeout)
            if (ack.header != 0x20 || ack.body.u8() != 0) {
                return BrokerOutcome.Done(AuthResult.Failed("握手响应异常"))
            }
            val code = ack.body.u8()
            val properties = ack.body.properties()
            if (code == 0x9c || code == 0x9d) {
                val reference = properties.serverReference
                    ?: return BrokerOutcome.Done(AuthResult.Failed("缺少重定向节点"))
                if (!brokerReferencePattern.matches(reference) ||
                    reference.substringAfterLast(':').toIntOrNull() !in 1..65535
                ) {
                    return BrokerOutcome.Done(AuthResult.Failed("非法重定向节点"))
                }
                return BrokerOutcome.Redirect(reference)
            }
            if (code != 0) {
                return BrokerOutcome.Done(AuthResult.Failed("授权通道拒绝连接 ($code)"))
            }
            if (!socket.send(subscribePacket(topic))) {
                return BrokerOutcome.Done(AuthResult.Failed("订阅授权状态失败"))
            }
            val subAck = withTimeoutOrNull(HANDSHAKE_TIMEOUT_MS) { incoming.read() }
                ?: return BrokerOutcome.Done(AuthResult.Timeout)
            if (subAck.header != 0x90 || subAck.body.u16() != SUBSCRIPTION_ID) {
                return BrokerOutcome.Done(AuthResult.Failed("订阅确认异常"))
            }
            subAck.body.properties()
            if (subAck.body.u8() != 0) {
                return BrokerOutcome.Done(AuthResult.Failed("订阅授权被拒绝"))
            }
            onReady()
            coroutineScope {
                val keepAlive = properties.keepAlive ?: KEEP_ALIVE_SECONDS
                val heartbeat = launch {
                    if (keepAlive > 0) {
                        while (true) {
                            delay(minOf(keepAlive * 500L, 20_000L))
                            if (!socket.send(mqttPing)) {
                                messages.close(IllegalStateException("心跳中断"))
                                break
                            }
                        }
                    }
                }
                try {
                    BrokerOutcome.Done(awaitConfirmation(incoming, topic, qrcodeId, onScanned))
                } finally {
                    heartbeat.cancel()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "authorizeOnBroker failed", e)
            BrokerOutcome.Done(AuthResult.Failed(e.message ?: "授权连接中断"))
        } finally {
            messages.cancel()
            socket.cancel()
        }
    }

    private suspend fun awaitConfirmation(
        incoming: MqttPacketStream,
        topic: String,
        qrcodeId: String,
        onScanned: () -> Unit,
    ): AuthResult {
        var scanned = false
        while (true) {
            val packet = incoming.read()
            when (packet.header) {
                0xd0 -> Unit // PINGRESP
                0xe0 -> return AuthResult.Failed("连接被服务端关闭")
                0x30, 0x31 -> {
                    val publishedTopic = packet.body.utf8()
                    val type = packet.body.properties().eventType
                    if (publishedTopic != topic) continue
                    when (type) {
                        "scanned" -> if (!scanned) {
                            scanned = true
                            onScanned()
                        }
                        "canceled" -> return AuthResult.Canceled
                        "timeout" -> return AuthResult.Timeout
                        "loginFailed" -> return AuthResult.Failed("授权登录失败")
                        "cookies" -> {
                            parseCookieEvent(packet.body.remainingText(), qrcodeId)?.let { return it }
                        }
                    }
                }
            }
        }
    }

    private fun parseCookieEvent(payloadText: String, qrcodeId: String): AuthResult.Success? {
        val json = runCatching { JSONObject(payloadText) }.getOrNull() ?: return null
        for (key in listOf("qrcodeId", "qrcodeID", "qrCodeId", "qrCodeID")) {
            val v = json.optString(key, "")
            if (v.isNotEmpty() && v != qrcodeId) return null
        }
        val cookies = json.optJSONObject("cookies") ?: return null
        val musicId = cookies.optJSONObject("qqmusic_uin")?.optString("value", "").orEmpty()
            .ifEmpty { cookies.optString("qqmusic_uin", "") }
        val token = cookies.optJSONObject("qqmusic_key")?.optString("value", "").orEmpty()
            .ifEmpty { cookies.optString("qqmusic_key", "") }
        if (!musicIdPattern.matches(musicId) || token.isBlank() || token.length > 4096) return null
        return AuthResult.Success(musicId = musicId, musicKey = token)
    }

    private fun connectPacket(clientId: String, qrcodeId: String): ByteString = mqttPacket(0x10) {
        mqttString("MQTT")
        writeByte(5)
        writeByte(2)
        writeShort(KEEP_ALIVE_SECONDS)
        mqttProperties {
            writeByte(0x15)
            mqttString("pass")
            mqttUserProperty("tmeAppID", "qqmusic")
            mqttUserProperty("business", "management")
            mqttUserProperty("hashTag", qrcodeId)
            mqttUserProperty("clientTag", "management.user")
            mqttUserProperty("userID", qrcodeId)
        }
        mqttString(clientId)
    }

    private fun subscribePacket(topic: String): ByteString = mqttPacket(0x82) {
        writeShort(SUBSCRIPTION_ID)
        mqttProperties {
            mqttUserProperty("authorization", "tmelogin")
            mqttUserProperty("pubsub", "unicast")
        }
        mqttString(topic)
        writeByte(0)
    }

    private fun mqttPacket(header: Int, fill: Buffer.() -> Unit): ByteString {
        val body = Buffer().apply(fill)
        return Buffer().apply {
            writeByte(header)
            mqttSection(body)
        }.readByteString()
    }

    private fun Buffer.mqttProperties(fill: Buffer.() -> Unit) = mqttSection(Buffer().apply(fill))

    private fun Buffer.mqttUserProperty(name: String, value: String) {
        writeByte(0x26)
        mqttString(name)
        mqttString(value)
    }

    private fun Buffer.mqttString(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeShort(bytes.size)
        write(bytes)
    }

    private fun Buffer.mqttSection(body: Buffer) {
        var size = body.size.toInt()
        do {
            val value = size and 0x7f
            size = size ushr 7
            writeByte(value or if (size == 0) 0 else 0x80)
        } while (size != 0)
        writeAll(body)
    }

    private class MqttPacket(val header: Int, val body: MqttFields)

    private class MqttPacketStream(private val messages: Channel<ByteString>) {
        private val pending = Buffer()

        private suspend fun awaitBytes(size: Int) {
            while (pending.size < size) pending.write(messages.receive())
        }

        suspend fun read(): MqttPacket {
            awaitBytes(2)
            val header = pending.readByte().toInt() and 0xff
            var count = 0
            repeat(4) { index ->
                awaitBytes(1)
                val part = pending.readByte().toInt() and 0xff
                count = count or ((part and 0x7f) shl (7 * index))
                if (count > MAX_PACKET_BYTES) throw IllegalStateException("MQTT 包过大")
                if (part < 0x80) {
                    awaitBytes(count)
                    return MqttPacket(header, MqttFields(pending.readByteString(count.toLong())))
                }
            }
            throw IllegalStateException("MQTT 长度编码错误")
        }
    }

    private class MqttProperties {
        var eventType: String? = null
        var serverReference: String? = null
        var keepAlive: Int? = null
    }

    private class MqttFields(private val bytes: ByteString) {
        private var position = 0
        val exhausted: Boolean get() = position == bytes.size

        fun u8(): Int {
            if (exhausted) throw IllegalStateException("MQTT 数据截断")
            return bytes[position++].toInt() and 0xff
        }

        fun u16(): Int = (u8() shl 8) or u8()

        private fun variable(): Int {
            var value = 0
            repeat(4) { index ->
                val part = u8()
                value = value or ((part and 0x7f) shl (7 * index))
                if (part < 0x80) return value
            }
            throw IllegalStateException("MQTT 变长整型异常")
        }

        private fun take(size: Int): ByteString {
            if (size > bytes.size - position) throw IllegalStateException("MQTT 越界读取")
            val value = bytes.substring(position, position + size)
            position += size
            return value
        }

        fun utf8(): String = decodeStrictUtf8(take(u16()))

        fun remainingText(): String = decodeStrictUtf8(take(bytes.size - position))

        fun properties(): MqttProperties {
            val properties = MqttFields(take(variable()))
            return MqttProperties().apply {
                while (!properties.exhausted) {
                    when (properties.variable()) {
                        0x01, 0x24, 0x25, 0x28, 0x29, 0x2a -> properties.u8()
                        0x02, 0x11, 0x27 -> properties.take(4)
                        0x03, 0x08, 0x12, 0x15, 0x1a, 0x1f -> properties.utf8()
                        0x09, 0x16 -> properties.take(properties.u16())
                        0x0b -> properties.variable()
                        0x13 -> keepAlive = properties.u16()
                        0x1c -> serverReference = properties.utf8()
                        0x21, 0x22, 0x23 -> properties.u16()
                        0x26 -> {
                            val name = properties.utf8()
                            val value = properties.utf8()
                            if (name == "type") eventType = value
                        }
                        else -> throw IllegalStateException("未知 MQTT 属性")
                    }
                }
            }
        }
    }

    private fun decodeStrictUtf8(bytes: ByteString): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
    } catch (_: CharacterCodingException) {
        throw IllegalStateException("MQTT UTF-8 解码失败")
    }
}
