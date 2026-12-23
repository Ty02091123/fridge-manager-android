package com.fridge.fridgeapp.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class DeepSeekClient(
    private val endpoint: String = DEFAULT_ENDPOINT
) {
    suspend fun chatJson(
        apiKey: String,
        systemPrompt: String,
        userPrompt: String
    ): String = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) { "请先在 AI 设置中填写 DeepSeek API Key" }
        val body = JSONObject().apply {
            put("model", "deepseek-chat")
            put("temperature", 0.2)
            put("stream", false)
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
            )
            put("response_format", JSONObject().put("type", "json_object"))
        }.toString()

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        try {
            connection.outputStream.use { output ->
                output.write(body.toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseText = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            if (status !in 200..299) {
                throw AiServiceException(responseMessage(status, responseText))
            }
            extractContent(responseText)
        } catch (error: AiServiceException) {
            throw error
        } catch (error: Exception) {
            throw AiServiceException("无法连接 AI 服务，请检查网络后重试", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun extractContent(responseText: String): String {
        val content = JSONObject(responseText)
            .optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
        if (content.isBlank()) throw AiServiceException("AI 没有返回有效内容")
        return content
            .trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    private fun responseMessage(status: Int, body: String): String {
        val serverMessage = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()
        return when (status) {
            401 -> "DeepSeek API Key 无效，请检查设置"
            402 -> "DeepSeek 账户余额不足"
            429 -> "AI 请求过于频繁，请稍后再试"
            in 500..599 -> "DeepSeek 服务暂时不可用，请稍后重试"
            else -> if (serverMessage.isBlank()) {
                "AI 请求失败（HTTP $status）"
            } else {
                "AI 请求失败：$serverMessage"
            }
        }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.deepseek.com/chat/completions"
    }
}

class AiServiceException(message: String, cause: Throwable? = null) :
    Exception(message, cause)
