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

private data class VersionManifestDto(
    val versionCode: Int? = null,
    val versionName: String? = null,
    val tagName: String? = null,
    val apkUrl: String? = null,
    val releaseUrl: String? = null,
    val releaseNotes: String? = null,
    val publishedAt: String? = null,
    val apkFileName: String? = null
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
 * Lightweight GitHub update checker using standard HttpURLConnection.
 *
 * Primary source: `https://raw.githubusercontent.com/{owner}/{repo}/main/version.json`
 * (no GitHub API rate limits and exact integer `versionCode` comparison).
 *
 * Automatic fallback: `https://api.github.com/repos/{owner}/{repo}/releases/latest`
 * if `version.json` is not present yet or cannot be parsed.
 */
object GitHubUpdateChecker {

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
     * Parses the repository root `version.json` manifest into [GitHubReleaseInfo].
     */
    fun parseVersionManifestJson(rawJson: String, repoSlug: String): Result<GitHubReleaseInfo> {
        return runCatching {
            val dto = manifestAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Could not parse version.json manifest.")
            val versionCode = dto.versionCode?.takeIf { it > 0 }
            val versionName = dto.versionName.orEmpty().trim()
            val rawTag = dto.tagName.orEmpty().trim()
            val tag = when {
                rawTag.isNotEmpty() -> rawTag
                versionName.isNotEmpty() -> if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName"
                versionCode != null -> "v1.0.$versionCode"
                else -> throw IllegalArgumentException("version.json is missing versionCode and versionName.")
            }

            val apkUrl = dto.apkUrl.orEmpty().trim().takeIf { ApkUpdateDownloader.isValidDownloadUrl(it) }
            val releaseUrl = dto.releaseUrl.orEmpty().trim()
                .takeIf { ApkUpdateDownloader.isValidDownloadUrl(it) }
                ?: "https://github.com/$repoSlug/releases/tag/$tag"

            val derivedFileName = dto.apkFileName.orEmpty().trim().ifBlank {
                apkUrl?.substringAfterLast('/')?.substringBefore('?')?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                    ?: "PeriodTimer-$tag.apk"
            }

            GitHubReleaseInfo(
                tagName = tag,
                title = "Period Timer $tag",
                releaseNotes = dto.releaseNotes.orEmpty().trim(),
                publishedAt = dto.publishedAt.orEmpty().trim().substringBefore("T"),
                htmlUrl = releaseUrl,
                apkDownloadUrl = apkUrl,
                apkFileName = derivedFileName,
                remoteVersionCode = versionCode,
                sourceLabel = "version.json"
            )
        }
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
                name.endsWith(".apk", ignoreCase = true) && ApkUpdateDownloader.isValidDownloadUrl(dlUrl)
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
     * Tries `raw.githubusercontent.com/{slug}/main/version.json` first and falls back to
     * GitHub Releases API if `version.json` is missing or unreadable.
     */
    fun checkLatestRelease(
        rawRepoInput: String,
        currentVersionName: String,
        currentVersionCode: Int
    ): UpdateCheckResult {
        val slug = normalizeRepoSlug(rawRepoInput)
            ?: return UpdateCheckResult.Error("Enter your GitHub repository as username/repo-name (or paste its GitHub URL).")

        val installedLabel = "v${currentVersionName.removePrefix("v")}"

        // 1. Primary: raw.githubusercontent.com version.json (no API rate limit, exact versionCode)
        val rawManifestOutcome = fetchRawVersionManifest(slug)
        if (rawManifestOutcome != null) {
            return buildUpdateResult(
                slug = slug,
                installedLabel = installedLabel,
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                release = rawManifestOutcome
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
        val endpoint = "${buildRawVersionJsonUrl(slug)}?t=${System.currentTimeMillis()}"
        var conn: HttpURLConnection? = null
        return try {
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
                parseVersionManifestJson(body, slug).getOrNull()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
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
                404 -> UpdateCheckResult.Error("No published release or version.json found for \"$slug\". Make sure the repo is public and has at least one release.")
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
