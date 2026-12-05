package com.example.domain

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?
)

private data class GitHubReleaseAssetDto(
    val name: String? = null,
    val browser_download_url: String? = null
)

private data class GitHubLatestReleaseDto(
    val tag_name: String? = null,
    val name: String? = null,
    val body: String? = null,
    val published_at: String? = null,
    val html_url: String? = null,
    val assets: List<GitHubReleaseAssetDto>? = null
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(
        val currentVersion: String,
        val release: GitHubReleaseInfo
    ) : UpdateCheckResult

    data class UpToDate(
        val currentVersion: String,
        val latestTag: String,
        val releaseUrl: String
    ) : UpdateCheckResult

    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Lightweight, Play-Policy compliant GitHub Releases update checker using standard HttpURLConnection.
 * Checks `/repos/{owner}/{repo}/releases/latest` on demand and lets the user open the official
 * GitHub release/APK download URL in their browser (no dynamic code loading or silent APK install).
 */
object GitHubUpdateChecker {

    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val releaseAdapter = moshi.adapter(GitHubLatestReleaseDto::class.java)

    /**
     * Normalizes user input such as "https://github.com/user/repo", "github.com/user/repo.git",
     * or "user/repo" into canonical "user/repo", or returns null if invalid.
     */
    fun normalizeRepoSlug(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("github.com/")
            .trim('/')
            .removeSuffix(".git")
            .substringBefore("/releases")
            .substringBefore("/actions")
            .trim('/')
        return cleaned.takeIf { REPO_SLUG_REGEX.matches(it) }
    }

    /**
     * Extracts numeric version parts from a version string or tag (e.g. "v1.0.12" -> [1, 0, 12]).
     */
    fun parseVersionParts(raw: String): List<Int> {
        val stripped = raw.trim().removePrefix("v").removePrefix("V")
        return Regex("\\d+").findAll(stripped)
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
    }

    /**
     * Returns true if [remoteTag] represents a newer release than the installed app
     * ([currentVersionName], [currentVersionCode]).
     */
    fun isRemoteNewer(
        currentVersionName: String,
        currentVersionCode: Int,
        remoteTag: String
    ): Boolean {
        val localParts = parseVersionParts(currentVersionName)
        val remoteParts = parseVersionParts(remoteTag)
        if (remoteParts.isEmpty()) return false

        val maxLen = maxOf(localParts.size, remoteParts.size)
        for (i in 0 until maxLen) {
            val l = localParts.getOrElse(i) { 0 }
            val r = remoteParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }

        // If semantic parts tie (e.g. 1.0 vs 1.0.0), check trailing build number against versionCode
        val remoteBuild = remoteParts.lastOrNull() ?: 0
        return remoteParts.size >= 3 && remoteBuild > currentVersionCode
    }

    /**
     * Parses a GitHub `/releases/latest` JSON response into [GitHubReleaseInfo].
     */
    fun parseLatestReleaseJson(rawJson: String): Result<GitHubReleaseInfo> {
        return runCatching {
            val dto = releaseAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Could not parse GitHub release response.")
            val tag = dto.tag_name.orEmpty().trim()
            if (tag.isEmpty()) {
                throw IllegalArgumentException("No published release tag found.")
            }
            val title = dto.name.orEmpty().trim().ifEmpty { tag }
            val body = dto.body.orEmpty().trim()
            val publishedAt = dto.published_at.orEmpty().trim().substringBefore("T")
            val htmlUrl = dto.html_url.orEmpty().trim()

            val apkAsset = dto.assets.orEmpty().firstOrNull { asset ->
                val name = asset.name.orEmpty().trim()
                val dlUrl = asset.browser_download_url.orEmpty().trim()
                name.endsWith(".apk", ignoreCase = true) && dlUrl.startsWith("https://")
            }

            GitHubReleaseInfo(
                tagName = tag,
                title = title,
                releaseNotes = body,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                apkDownloadUrl = apkAsset?.browser_download_url?.trim(),
                apkFileName = apkAsset?.name?.trim()
            )
        }
    }

    /**
     * Queries GitHub Releases API synchronously (call on Dispatchers.IO).
     */
    fun checkLatestRelease(
        rawRepoInput: String,
        currentVersionName: String,
        currentVersionCode: Int
    ): UpdateCheckResult {
        val slug = normalizeRepoSlug(rawRepoInput)
            ?: return UpdateCheckResult.Error("Enter your GitHub repository as username/repo-name (or paste its GitHub URL).")

        val endpoint = "https://api.github.com/repos/$slug/releases/latest"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PeriodTimer-Android")
            }
            val code = conn.responseCode
            when (code) {
                200 -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parseLatestReleaseJson(body).getOrElse { err ->
                        return UpdateCheckResult.Error(err.message ?: "Could not read GitHub release details.")
                    }
                    val installedLabel = "v${currentVersionName.removePrefix("v")}"
                    if (isRemoteNewer(currentVersionName, currentVersionCode, parsed.tagName)) {
                        UpdateCheckResult.UpdateAvailable(
                            currentVersion = installedLabel,
                            release = parsed
                        )
                    } else {
                        UpdateCheckResult.UpToDate(
                            currentVersion = installedLabel,
                            latestTag = parsed.tagName,
                            releaseUrl = parsed.htmlUrl.ifBlank { "https://github.com/$slug/releases" }
                        )
                    }
                }
                404 -> UpdateCheckResult.Error("No published release found for \"$slug\". Make sure the repo is public and has at least one GitHub Release.")
                403 -> UpdateCheckResult.Error("GitHub API rate limit reached. Try again in a few minutes.")
                else -> UpdateCheckResult.Error("GitHub returned HTTP $code while checking for updates.")
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("Could not reach GitHub. Check your internet connection (${e.javaClass.simpleName}).")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Returns true when an automatic startup check found a newer release that the user
     * has not explicitly chosen to ignore.
     */
    fun shouldShowAutomaticPopup(
        autoCheckEnabled: Boolean,
        ignoredUpdateTag: String,
        result: UpdateCheckResult
    ): Boolean {
        if (!autoCheckEnabled) return false
        if (result !is UpdateCheckResult.UpdateAvailable) return false
        val remoteTag = result.release.tagName.trim()
        if (remoteTag.isEmpty()) return false
        return !remoteTag.equals(ignoredUpdateTag.trim(), ignoreCase = true)
    }
}
