package com.example.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "RemoteLockManager"

enum class RemoteVersionStatus {
    NOT_CONFIGURED,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    LOCKED,
    CHECK_FAILED
}

data class RemoteLockState(
    val status: RemoteVersionStatus = RemoteVersionStatus.NOT_CONFIGURED,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val latestVersionName: String = "",
    val latestVersionCode: Int? = null,
    val title: String = "",
    val message: String = "",
    val releaseNotes: String = "",
    val updateUrl: String = "",
    val isLocked: Boolean = false,
    val hasUpdate: Boolean = false,
    val errorMessage: String? = null,
    val lastCheckedAtMs: Long = 0L
)

class RemoteLockManager(private val context: Context) {

    suspend fun checkRemoteStatus(sourceInput: String): RemoteLockState = withContext(Dispatchers.IO) {
        val trimmed = sourceInput.trim()
        if (trimmed.isEmpty()) {
            return@withContext RemoteLockState(status = RemoteVersionStatus.NOT_CONFIGURED)
        }

        try {
            val resolved = resolveSource(trimmed)
            val result = when (resolved) {
                is ResolvedSource.GitHubRepo -> fetchFromGitHubReleases(resolved.owner, resolved.repo)
                is ResolvedSource.DirectJsonUrl -> fetchFromJsonUrl(resolved.url)
            }
            result.copy(lastCheckedAtMs = System.currentTimeMillis())
        } catch (e: Exception) {
            Log.w(TAG, "Remote lock/update check failed", e)
            RemoteLockState(
                status = RemoteVersionStatus.CHECK_FAILED,
                errorMessage = e.localizedMessage ?: "GitHub se update check nahi ho paya."
            )
        }
    }

    fun launchUpdateUrl(url: String): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open GitHub update URL", e)
            false
        }
    }

    private sealed interface ResolvedSource {
        data class GitHubRepo(val owner: String, val repo: String) : ResolvedSource
        data class DirectJsonUrl(val url: String) : ResolvedSource
    }

    private fun resolveSource(input: String): ResolvedSource {
        if (input.startsWith("https://github.com/", ignoreCase = true) ||
            input.startsWith("http://github.com/", ignoreCase = true)
        ) {
            val path = input.substringAfter("github.com/", "").trim('/')
            val parts = path.split('/').filter { it.isNotBlank() }
            if (parts.size >= 2) {
                return ResolvedSource.GitHubRepo(parts[0], parts[1].removeSuffix(".git"))
            }
        }
        if (input.startsWith("https://", ignoreCase = true)) {
            return ResolvedSource.DirectJsonUrl(input)
        }
        val cleanedRepo = input.trim('/').removeSuffix(".git")
        val parts = cleanedRepo.split('/').filter { it.isNotBlank() }
        if (parts.size == 2) {
            return ResolvedSource.GitHubRepo(parts[0], parts[1])
        }
        throw IllegalArgumentException("Valid GitHub repo (owner/repo) ya HTTPS JSON URL daalein.")
    }

    private fun fetchFromGitHubReleases(owner: String, repo: String): RemoteLockState {
        val latestUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val releaseJson = try {
            JSONObject(httpGet(latestUrl, isGitHubApi = true))
        } catch (e: HttpNotFoundException) {
            // Fallback to /releases list in case latest release is a prerelease
            val listUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=1"
            val array = JSONArray(httpGet(listUrl, isGitHubApi = true))
            if (array.length() == 0) {
                return RemoteLockState(
                    status = RemoteVersionStatus.UP_TO_DATE,
                    message = "Abhi is GitHub repository par koi release publish nahi hui hai."
                )
            }
            array.getJSONObject(0)
        }

        val tagName = releaseJson.optString("tag_name", "").trim()
        val releaseName = releaseJson.optString("name", "").trim()
        val body = releaseJson.optString("body", "")
        val htmlUrl = releaseJson.optString("html_url", "https://github.com/$owner/$repo/releases")

        val assets = releaseJson.optJSONArray("assets")
        var apkDownloadUrl = ""
        var configJsonUrl = ""

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "")
                if (apkDownloadUrl.isEmpty() && name.endsWith(".apk", ignoreCase = true)) {
                    apkDownloadUrl = downloadUrl
                }
                if (configJsonUrl.isEmpty() && (
                        name.equals("bela-config.json", ignoreCase = true) ||
                            name.equals("remote-lock.json", ignoreCase = true) ||
                            name.equals("version.json", ignoreCase = true)
                        )
                ) {
                    configJsonUrl = downloadUrl
                }
            }
        }

        val preferredUpdateUrl = apkDownloadUrl.ifBlank { htmlUrl }

        // If a dedicated JSON config file is attached to the release, let it take precedence
        if (configJsonUrl.isNotBlank()) {
            val fromAsset = fetchFromJsonUrl(configJsonUrl)
            return if (fromAsset.updateUrl.isBlank()) {
                fromAsset.copy(updateUrl = preferredUpdateUrl)
            } else {
                fromAsset
            }
        }

        // Otherwise check if release body contains an embedded ```json { ... } ``` block
        val embeddedJson = extractEmbeddedJson(body)
        if (embeddedJson != null) {
            return evaluateConfigJson(
                json = embeddedJson,
                fallbackVersionName = cleanVersionTag(tagName).ifBlank { releaseName },
                fallbackUpdateUrl = preferredUpdateUrl,
                fallbackNotes = cleanReleaseNotes(body)
            )
        }

        // Parse simple tags inside the GitHub release body
        val latestVersionName = cleanVersionTag(tagName).ifBlank { cleanVersionTag(releaseName) }
        val latestVersionCode = extractIntDirective(body, "LATEST_CODE", "VERSION_CODE", "LATEST_VERSION_CODE")
        val minSupportedCode = extractIntDirective(body, "LOCK_BELOW_CODE", "MIN_VERSION_CODE", "MIN_SUPPORTED_CODE")
        val lockAll = body.contains("[LOCK_ALL]", ignoreCase = true) ||
            extractBoolDirective(body, "FORCE_LOCK", "LOCK_ALL")
        val lockedVersionNames = extractCsvDirective(body, "LOCK_VERSION", "LOCKED_VERSIONS")
        val customLockMessage = extractStringDirective(body, "LOCK_MESSAGE")

        val currentCode = BuildConfig.VERSION_CODE
        val currentName = BuildConfig.VERSION_NAME
        val hasUpdate = (latestVersionCode != null && latestVersionCode > currentCode) ||
            (latestVersionName.isNotBlank() && compareVersions(latestVersionName, currentName) > 0)

        val isCodeLocked = minSupportedCode != null && currentCode < minSupportedCode
        val isNameLocked = lockedVersionNames.any { it.equals(currentName, ignoreCase = true) }
        val isForceLocked = lockAll && (hasUpdate || body.contains("[LOCK_ALL]", ignoreCase = true))
        val isLocked = isCodeLocked || isNameLocked || isForceLocked

        val status = when {
            isLocked -> RemoteVersionStatus.LOCKED
            hasUpdate -> RemoteVersionStatus.UPDATE_AVAILABLE
            else -> RemoteVersionStatus.UP_TO_DATE
        }

        val title = when (status) {
            RemoteVersionStatus.LOCKED -> "Bela Version Locked"
            RemoteVersionStatus.UPDATE_AVAILABLE -> "New Bela Update Available"
            else -> "Bela Up To Date"
        }

        val defaultLockMsg = if (hasUpdate && latestVersionName.isNotBlank()) {
            "Bela v$currentName ab band kar diya gaya hai. Aage chalane ke liye GitHub se v$latestVersionName update install karein."
        } else {
            "Bela ka yeh version ($currentName) developer dwara remotely lock kar diya gaya hai."
        }

        val message = when (status) {
            RemoteVersionStatus.LOCKED -> customLockMessage.ifBlank { defaultLockMsg }
            RemoteVersionStatus.UPDATE_AVAILABLE ->
                "GitHub Release par Bela v${latestVersionName.ifBlank { "new" }} uplabdh hai. Update karne ke liye 'Update' par tap karein."
            else -> "Aap Bela ka latest version v$currentName (Build $currentCode) chala rahe hain."
        }

        return RemoteLockState(
            status = status,
            currentVersionName = currentName,
            currentVersionCode = currentCode,
            latestVersionName = latestVersionName,
            latestVersionCode = latestVersionCode,
            title = title,
            message = message,
            releaseNotes = cleanReleaseNotes(body),
            updateUrl = preferredUpdateUrl,
            isLocked = isLocked,
            hasUpdate = hasUpdate
        )
    }

    private fun fetchFromJsonUrl(url: String): RemoteLockState {
        val raw = httpGet(url, isGitHubApi = false)
        val json = JSONObject(raw)
        return evaluateConfigJson(json)
    }

    private fun evaluateConfigJson(
        json: JSONObject,
        fallbackVersionName: String = "",
        fallbackUpdateUrl: String = "",
        fallbackNotes: String = ""
    ): RemoteLockState {
        val currentCode = BuildConfig.VERSION_CODE
        val currentName = BuildConfig.VERSION_NAME

        val latestCode = if (json.has("latestVersionCode")) json.optInt("latestVersionCode") else null
        val latestName = json.optString("latestVersionName", fallbackVersionName).trim()
        val minSupportedCode = if (json.has("minSupportedVersionCode")) json.optInt("minSupportedVersionCode") else null
        val lockAllVersions = json.optBoolean("lockAllVersions", false)
        val forceLock = json.optBoolean("forceLock", false)

        val lockedCodes = mutableSetOf<Int>()
        json.optJSONArray("lockedVersionCodes")?.let { arr ->
            for (i in 0 until arr.length()) {
                lockedCodes.add(arr.optInt(i))
            }
        }

        val lockedNames = mutableSetOf<String>()
        json.optJSONArray("lockedVersionNames")?.let { arr ->
            for (i in 0 until arr.length()) {
                val v = arr.optString(i).trim()
                if (v.isNotEmpty()) lockedNames.add(v)
            }
        }

        val hasUpdate = (latestCode != null && latestCode > currentCode) ||
            (latestName.isNotBlank() && compareVersions(latestName, currentName) > 0)

        val isLocked = lockAllVersions ||
            (minSupportedCode != null && currentCode < minSupportedCode) ||
            (currentCode in lockedCodes) ||
            lockedNames.any { it.equals(currentName, ignoreCase = true) } ||
            (forceLock && hasUpdate)

        val status = when {
            isLocked -> RemoteVersionStatus.LOCKED
            hasUpdate -> RemoteVersionStatus.UPDATE_AVAILABLE
            else -> RemoteVersionStatus.UP_TO_DATE
        }

        val apkUrl = json.optString("apkDownloadUrl", "").trim()
        val releasePageUrl = json.optString("updateUrl", "").trim()
        val finalUrl = apkUrl.ifBlank { releasePageUrl }.ifBlank { fallbackUpdateUrl }

        val customTitle = json.optString("lockTitle", "").trim()
        val customLockMessage = json.optString("lockMessage", "").trim()
        val customUpdateMessage = json.optString("updateMessage", "").trim()
        val notes = json.optString("releaseNotes", fallbackNotes).trim()

        val title = when (status) {
            RemoteVersionStatus.LOCKED -> customTitle.ifBlank { "Bela Version Locked" }
            RemoteVersionStatus.UPDATE_AVAILABLE -> "New Bela Update Available"
            else -> "Bela Up To Date"
        }

        val message = when (status) {
            RemoteVersionStatus.LOCKED -> customLockMessage.ifBlank {
                if (hasUpdate && latestName.isNotBlank()) {
                    "Bela v$currentName ab band kar diya gaya hai. Naya version v$latestName GitHub se update karein."
                } else {
                    "Bela ka yeh version ($currentName) ab band kar diya gaya hai."
                }
            }
            RemoteVersionStatus.UPDATE_AVAILABLE -> customUpdateMessage.ifBlank {
                "Bela v${latestName.ifBlank { "new" }} GitHub Release par tayyar hai. Update karne ke liye neeche Update par tap karein."
            }
            else -> "Aap Bela ka latest version v$currentName (Build $currentCode) chala rahe hain."
        }

        return RemoteLockState(
            status = status,
            currentVersionName = currentName,
            currentVersionCode = currentCode,
            latestVersionName = latestName,
            latestVersionCode = latestCode,
            title = title,
            message = message,
            releaseNotes = notes,
            updateUrl = finalUrl,
            isLocked = isLocked,
            hasUpdate = hasUpdate
        )
    }

    private fun httpGet(urlString: String, isGitHubApi: Boolean): String {
        val url = URL(urlString)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "Bela-Android/${BuildConfig.VERSION_NAME}")
            if (isGitHubApi) {
                setRequestProperty("Accept", "application/vnd.github+json")
            }
        }
        return try {
            val code = conn.responseCode
            if (code == 404) {
                throw HttpNotFoundException("HTTP 404 for $urlString")
            }
            if (code !in 200..299) {
                throw IllegalStateException("GitHub server returned HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private class HttpNotFoundException(message: String) : Exception(message)

    private fun cleanVersionTag(tag: String): String =
        tag.trim().removePrefix("v").removePrefix("V").substringBefore("-").trim()

    private fun compareVersions(remote: String, local: String): Int {
        val rParts = remote.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val lParts = local.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }

    private fun extractEmbeddedJson(body: String): JSONObject? {
        val regex = Regex("```json\\s*(\\{[\\s\\S]*?\\})\\s*```", RegexOption.IGNORE_CASE)
        val match = regex.find(body)?.groupValues?.getOrNull(1) ?: return null
        return try {
            JSONObject(match)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractIntDirective(body: String, vararg keys: String): Int? {
        for (key in keys) {
            val pattern = Regex("""(?:\[$key\s*:\s*(\d+)\]|$key\s*[:=]\s*(\d+))""", RegexOption.IGNORE_CASE)
            val m = pattern.find(body)
            val valStr = m?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
            val parsed = valStr?.toIntOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun extractBoolDirective(body: String, vararg keys: String): Boolean {
        for (key in keys) {
            val pattern = Regex("""(?:\[$key\s*:\s*(true|false)\]|$key\s*[:=]\s*(true|false))""", RegexOption.IGNORE_CASE)
            val m = pattern.find(body)
            val valStr = m?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
            if (valStr.equals("true", ignoreCase = true)) return true
        }
        return false
    }

    private fun extractStringDirective(body: String, vararg keys: String): String {
        for (key in keys) {
            val pattern = Regex("""(?:\[$key\s*:\s*([^\]\r\n]+)\]|$key\s*[:=]\s*([^\r\n]+))""", RegexOption.IGNORE_CASE)
            val m = pattern.find(body)
            val valStr = m?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.trim()
            if (!valStr.isNullOrBlank()) return valStr
        }
        return ""
    }

    private fun extractCsvDirective(body: String, vararg keys: String): List<String> {
        val raw = extractStringDirective(body, *keys)
        if (raw.isBlank()) return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun cleanReleaseNotes(body: String): String {
        return body
            .replace(Regex("```json[\\s\\S]*?```", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[(?:LOCK_BELOW_CODE|LATEST_CODE|LOCK_ALL|FORCE_LOCK|LOCK_VERSION|LOCK_MESSAGE)[^\]]*\]""", RegexOption.IGNORE_CASE), "")
            .trim()
            .take(360)
    }
}
