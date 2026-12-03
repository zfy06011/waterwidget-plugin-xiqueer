package com.water.widget.plugin.xiqueer.api

import com.water.widget.plugin.xiqueer.model.ApiError
import com.water.widget.plugin.xiqueer.model.ApiResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 网关客户端。
 *
 * 说明：
 *  - 使用 HttpURLConnection，避免引入 OkHttp 依赖（插件体积与升级独立性考虑）。
 *  - 所有网络调用都在 IO 调度器执行，绝不阻塞主线程或 Binder 线程。
 *  - 不做静默重试；重试策略由上层 SyncManager 统一控制（指数退避 + 尊重 Retry-After）。
 *  - 日志只记录路径与状态码，绝不记录完整 body（可能含 token）。
 */
class GatewayClient(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
    private val userAgent: String = "okhttp/3.10.0"
) {

    /**
     * 以表单方式 POST 到网关。
     *
     * @param serviceUrl 网关基地址，来自登录响应的 serviceurl
     * @param path       控制器路径，例如 wap/wapController.jsp
     * @param form       已编码的表单字段
     */
    suspend fun postForm(
        serviceUrl: String,
        path: String,
        form: Map<String, String>
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val base = serviceUrl.trimEnd('/')
        val urlString = "$base/${path.trimStart('/')}"

        val url = try {
            URL(urlString)
        } catch (_: Exception) {
            return@withContext ApiResult.Error(
                ApiError.SCHOOL_UNSUPPORTED, "服务地址格式不正确"
            )
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                // 学校网关可能长期是 http，这里不做强制升级，由上层决定是否提示风险
            }

            val body = form.entries.joinToString("&") { (k, v) ->
                "${encode(k)}=${encode(v)}"
            }.toByteArray(Charsets.UTF_8)

            connection.outputStream.use { it.write(body) }

            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext when (code) {
                    401, 403 -> ApiResult.Error(ApiError.ACCESS_DENIED, "服务端拒绝访问（$code）")
                    429 -> ApiResult.Error(ApiError.RATE_LIMITED, "请求过于频繁，请稍后再试")
                    in 500..599 -> ApiResult.Error(ApiError.SERVER_ERROR, "服务异常（$code）")
                    else -> ApiResult.Error(ApiError.UNKNOWN, "请求失败（$code）")
                }
            }

            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            // 空 body 是青果系的常见应答（走错分支或身份字段不对），必须单独识别
            if (text.isBlank()) {
                return@withContext ApiResult.Error(
                    ApiError.PARSE_ERROR,
                    "服务端返回空内容，可能是学校分支不匹配或参数不被接受"
                )
            }
            ApiResult.Success(text)
        } catch (_: SocketTimeoutException) {
            ApiResult.Error(ApiError.TIMEOUT, "请求超时")
        } catch (_: UnknownHostException) {
            ApiResult.Error(ApiError.NETWORK_ERROR, "无法解析服务地址")
        } catch (_: IOException) {
            ApiResult.Error(ApiError.NETWORK_ERROR, "网络连接失败")
        } catch (t: Throwable) {
            ApiResult.Error(ApiError.UNKNOWN, "请求异常", t.javaClass.simpleName)
        } finally {
            connection?.disconnect()
        }
    }

    private fun encode(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8")
}
