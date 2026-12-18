package com.dailydeutsch

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    private const val PREFS = "dd_ai"
    private const val KEY_API = "gemini_api_key"
    private const val MODEL = "gemini-3.8-flash"

    fun getKey(c: Context): String {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_API, "") ?: ""
    }

    fun setKey(c: Context, key: String) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_API, key.trim()).apply()
    }

    fun ask(c: Context, prompt: String, callback: (String) -> Unit) {
        val apiKey = getKey(c)
        if (apiKey.isBlank()) {
            callback("Please paste your Gemini API key above first.")
            return
        }
        Thread {
            val result = try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 10000
                    readTimeout = 15000
                    doOutput = true
                }
                val body = JSONObject()
                    .put(
                        "contents", JSONArray().put(
                            JSONObject().put(
                                "parts", JSONArray().put(
                                    JSONObject().put("text", prompt)
                                )
                            )
                        )
                    )
                    .put(
                        "generationConfig", JSONObject()
                            .put("temperature", 0.4)
                            .put("maxOutputTokens", 300)
                    )
                OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
                conn.disconnect()

                val json = JSONObject(text)
                if (json.has("error")) {
                    "Error: " + json.getJSONObject("error").optString("message", "Unknown API error")
                } else {
                    json.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .optString("text", "No response.")
                }
            } catch (e: Exception) {
                "Connection error: ${e.message ?: "check your internet or API key"}"
            }
            callback(result.trim())
        }.start()
    }
}
