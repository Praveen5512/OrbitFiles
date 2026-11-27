package com.orbitfiles.app.data.server

import com.orbitfiles.app.domain.model.RemoteFileEntry
import com.orbitfiles.app.domain.model.RemoteShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class RemoteServerClient {

    suspend fun fetchShares(baseUrl: String): Result<List<RemoteShare>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("$baseUrl/api/shares")
            val arr = JSONArray(body)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                RemoteShare(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    isAccessible = obj.optBoolean("isAccessible", true)
                )
            }
        }
    }

    suspend fun browseDirectory(
        baseUrl: String,
        shareId: String,
        relativePath: String
    ): Result<List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedShare = URLEncoder.encode(shareId, "UTF-8").replace("+", "%20")
            val encodedPath = URLEncoder.encode(relativePath, "UTF-8").replace("+", "%20")
            val body = httpGet("$baseUrl/api/shares/$encodedShare/browse?path=$encodedPath")
            val arr = JSONArray(body)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                RemoteFileEntry(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    isDirectory = obj.getBoolean("isDirectory"),
                    size = obj.optLong("size", 0L),
                    lastModified = obj.optLong("lastModified", 0L),
                    mimeType = obj.optString("mimeType", "application/octet-stream"),
                    relativePath = obj.optString("relativePath", ""),
                    streamUrl = obj.optString("streamUrl", ""),
                    downloadUrl = obj.optString("downloadUrl", "")
                )
            }
        }
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 8000
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code from server")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
