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
    val apkFileName: String?,
    val remoteVersionCode: Int? = null,
    val sourceLabel: String = "version.json"
)

internal data class VersionManifestDto(
    val versionCode: Int? = null,
    val version_code: Int? = null,
    val versionName: String? = null,
    val version_name: String? = null,
    val tagName: String? = null,
    val tag_name: String? = null,
    val apkUrl: String? = null,
    val apk_url: String? = null,
    val downloadUrl: String? = null,
    val download_url: String? = null,
    val apkDownloadUrl: String? = null,
    val releaseUrl: String? = null,
    val release_url: String? = null,
    val html_url: String? = null,
    val releaseNotes: String? = null,
    val release_notes: String? = null,
    val publishedAt: String? = null,
    val published_at: String? = null,
    val apkFileName: String? = null,
    val apk_file_name: String? = null
)

internal data class GitHubReleaseAssetDto(
    val name: String? = null,
    val content_type: String? = null,
    val browser_download_url: String? = null
)

internal data class GitHubLatestReleaseDto(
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
 * Lightweight GitHub update checker using standard HttpURLConnection.
 *
 * Primary source: `https://raw.githubusercontent.com/{owner}/{repo}/main/version.json`
 * (no GitHub API rate limits and exact integer `versionCode` comparison).
 *
 * Automatic fallback & enrichment: `https://api.github.com/repos/{owner}/{repo}/releases/...`
 * if `version.json` is not present yet, cannot be parsed, or omits a direct `.apk` link.
 */
object GitHubUpdateChecker {

    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val manifestAdapter = moshi.adapter(VersionManifestDto::class.java)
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
            .removePrefix("raw.githubusercontent.com/")
            .trim('/')
            .removeSuffix(".git")
            .substringBefore("/releases")
            .substringBefore("/actions")
            .substringBefore("/main/")
            .substringBefore("/master/")
            .trim('/')
        return cleaned.takeIf { REPO_SLUG_REGEX.matches(it) }
    }

    /**
     * Builds the raw.githubusercontent.com URL for the repository's root `version.json`.
     */
    fun buildRawVersionJsonUrl(repoSlug: String, branch: String = "main"): String {
        return "https://raw.githubusercontent.com/$repoSlug/$branch/version.json"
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
     * Returns true if the remote release represents a newer version than the installed app.
     * When [remoteVersionCode] is provided (> 0), integer versionCode comparison takes priority.
     */
    fun isRemoteNewer(
        currentVersionName: String,
        currentVersionCode: Int,
        remoteTag: String,
        remoteVersionCode: Int? = null
    ): Boolean {
        if (remoteVersionCode != null && remoteVersionCode > 0) {
            if (remoteVersionCode > currentVersionCode) return true
            if (remoteVersionCode < currentVersionCode) return false
        }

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

        val remoteBuild = remoteParts.lastOrNull() ?: 0
        return remoteParts.size >= 3 && remoteBuild > currentVersionCode
    }

    /**
     * Parses the repository root `version.json` manifest into [GitHubReleaseInfo],
     * accepting both camelCase and snake_case field variants.
     */
    fun parseVersionManifestJson(rawJson: String, repoSlug: String): Result<GitHubReleaseInfo> {
        return runCatching {
            val dto = manifestAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Could not parse version.json manifest.")
            val versionCode = (dto.versionCode ?: dto.version_code)?.takeIf { it > 0 }
            val versionName = firstNonBlank(dto.versionName, dto.version_name).orEmpty()
            val rawTag = firstNonBlank(dto.tagName, dto.tag_name).orEmpty()
            val tag = when {
                rawTag.isNotEmpty() -> rawTag
                versionName.isNotEmpty() -> if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName"
                versionCode != null -> "v1.0.$versionCode"
                else -> throw IllegalArgumentException("version.json is missing versionCode and versionName.")
            }

            val rawApkUrl = firstNonBlank(
                dto.apkUrl,
                dto.apk_url,
                dto.downloadUrl,
                dto.download_url,
                dto.apkDownloadUrl
            )
            val apkUrl = rawApkUrl?.takeIf { ApkUpdateDownloader.isValidDownloadUrl(it) }

            val rawReleaseUrl = firstNonBlank(dto.releaseUrl, dto.release_url, dto.html_url)
            val releaseUrl = rawReleaseUrl
                ?.takeIf { ApkUpdateDownloader.isValidDownloadUrl(it) }
                ?: "https://github.com/$repoSlug/releases/tag/$tag"

            val rawNotes = firstNonBlank(dto.releaseNotes, dto.release_notes).orEmpty()
            val rawPublished = firstNonBlank(dto.publishedAt, dto.published_at).orEmpty().substringBefore("T")
            val explicitFileName = firstNonBlank(dto.apkFileName, dto.apk_file_name)

            val derivedFileName = explicitFileName ?: (
                apkUrl?.substringAfterLast('/')?.substringBefore('?')?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                    ?: "PeriodTimer-$tag.apk"
                )

            GitHubReleaseInfo(
                tagName = tag,
                title = "Period Timer $tag",
                releaseNotes = rawNotes,
                publishedAt = rawPublished,
                htmlUrl = releaseUrl,
                apkDownloadUrl = apkUrl,
                apkFileName = derivedFileName,
                remoteVersionCode = versionCode,
                sourceLabel = "version.json"
            )
        }
    }

    /**
     * Parses a GitHub `/releases/latest` or `/releases/tags/{tag}` JSON response into [GitHubReleaseInfo].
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
                val mime = asset.content_type.orEmpty().trim()
                val looksLikeApk = name.endsWith(".apk", ignoreCase = true) ||
                    dlUrl.substringBefore('?').endsWith(".apk", ignoreCase = true) ||
                    mime.equals(APK_MIME_TYPE, ignoreCase = true)
                looksLikeApk && ApkUpdateDownloader.isValidDownloadUrl(dlUrl)
            }

            GitHubReleaseInfo(
                tagName = tag,
                title = title,
                releaseNotes = body,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                apkDownloadUrl = apkAsset?.browser_download_url?.trim(),
                apkFileName = apkAsset?.name?.trim(),
                remoteVersionCode = null,
                sourceLabel = "GitHub Releases API"
            )
        }
    }

    /**
     * Checks for updates synchronously (call on Dispatchers.IO).
     * Tries `raw.githubusercontent.com/{slug}/main|master/version.json` first and falls back to
     * GitHub Releases API if `version.json` is missing, unreadable, or lacks a direct APK asset URL.
     */
    fun checkLatestRelease(
        rawRepoInput: String,
        currentVersionName: String,
        currentVersionCode: Int
    ): UpdateCheckResult {
        val slug = normalizeRepoSlug(rawRepoInput)
            ?: return UpdateCheckResult.Error("Invalid GitHub repository configuration.")

        val installedLabel = "v${currentVersionName.removePrefix("v")}"

        // 1. Primary: raw.githubusercontent.com version.json (no API rate limit, exact versionCode)
        val rawManifestOutcome = fetchRawVersionManifest(slug)
        if (rawManifestOutcome != null) {
            // If version.json omitted apkUrl, try resolving the matching GitHub Release APK asset
            val enrichedRelease = if (rawManifestOutcome.apkDownloadUrl.isNullOrBlank()) {
                val releaseAsset = fetchReleaseByTagOrLatest(slug, rawManifestOutcome.tagName)
                if (!releaseAsset?.apkDownloadUrl.isNullOrBlank()) {
                    rawManifestOutcome.copy(
                        apkDownloadUrl = releaseAsset?.apkDownloadUrl,
                        apkFileName = releaseAsset?.apkFileName ?: rawManifestOutcome.apkFileName
                    )
                } else {
                    rawManifestOutcome
                }
            } else {
                rawManifestOutcome
            }

            return buildUpdateResult(
                slug = slug,
                installedLabel = installedLabel,
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                release = enrichedRelease
            )
        }

        // 2. Fallback: GitHub Releases API (/releases/latest)
        return checkViaReleasesApi(
            slug = slug,
            installedLabel = installedLabel,
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode
        )
    }

    private fun firstNonBlank(vararg values: String?): String? {
        for (value in values) {
            val trimmed = value?.trim()
            if (!trimmed.isNullOrEmpty()) return trimmed
        }
        return null
    }

    private fun buildUpdateResult(
        slug: String,
        installedLabel: String,
        currentVersionName: String,
        currentVersionCode: Int,
        release: GitHubReleaseInfo
    ): UpdateCheckResult {
        return if (isRemoteNewer(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                remoteTag = release.tagName,
                remoteVersionCode = release.remoteVersionCode
            )
        ) {
            UpdateCheckResult.UpdateAvailable(
                currentVersion = installedLabel,
                release = release
            )
        } else {
            UpdateCheckResult.UpToDate(
                currentVersion = installedLabel,
                latestTag = release.tagName,
                releaseUrl = release.htmlUrl.ifBlank { "https://github.com/$slug/releases" }
            )
        }
    }

    private fun fetchRawVersionManifest(slug: String): GitHubReleaseInfo? {
        for (branch in listOf("main", "master")) {
            val endpoint = "${buildRawVersionJsonUrl(slug, branch)}?t=${System.currentTimeMillis()}"
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "PeriodTimer-Android")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parseVersionManifestJson(body, slug).getOrNull()
                    if (parsed != null) return parsed
                }
            } catch (_: Exception) {
                // Try next branch or fall back cleanly to Releases API
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun fetchReleaseByTagOrLatest(slug: String, tagName: String): GitHubReleaseInfo? {
        val urls = listOf(
            "https://api.github.com/repos/$slug/releases/tags/$tagName",
            "https://api.github.com/repos/$slug/releases/latest"
        )
        for (endpoint in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "PeriodTimer-Android")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parseLatestReleaseJson(body).getOrNull()
                    if (parsed != null && !parsed.apkDownloadUrl.isNullOrBlank()) {
                        return parsed
                    }
                }
            } catch (_: Exception) {
                // Continue to next endpoint
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun checkViaReleasesApi(
        slug: String,
        installedLabel: String,
        currentVersionName: String,
        currentVersionCode: Int
    ): UpdateCheckResult {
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
            when (val code = conn.responseCode) {
                200 -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parseLatestReleaseJson(body).getOrElse { err ->
                        return UpdateCheckResult.Error(err.message ?: "Could not read GitHub release details.")
                    }
                    buildUpdateResult(
                        slug = slug,
                        installedLabel = installedLabel,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                        release = parsed
                    )
                }
                404 -> UpdateCheckResult.Error("No published release or version.json found for \"$slug\".")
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
