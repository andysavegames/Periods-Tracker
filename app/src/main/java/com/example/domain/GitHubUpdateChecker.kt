package com.example.domain

import com.example.data.SharedMoshi
import com.squareup.moshi.Types
import java.net.HttpURLConnection
import java.net.URL

enum class UpdateChannel(
    val id: String,
    val manifestFileName: String,
    val displayLabel: String
) {
    DEBUG(
        id = "debug",
        manifestFileName = "version-debug.json",
        displayLabel = "Debug (v1)"
    ),
    STABLE(
        id = "stable",
        manifestFileName = "version.json",
        displayLabel = "Stable (v2)"
    );

    companion object {
        fun fromId(raw: String?): UpdateChannel {
            return if (raw?.trim().equals("debug", ignoreCase = true)) DEBUG else STABLE
        }
    }
}

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val remoteVersionCode: Int? = null,
    val sourceLabel: String = "version.json",
    val channel: UpdateChannel = UpdateChannel.STABLE
)

internal data class VersionManifestDto(
    val channel: String? = null,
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
    val draft: Boolean? = null,
    val prerelease: Boolean? = null,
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
 * Lightweight channel-aware GitHub update checker using standard HttpURLConnection.
 *
 * - Normal / Stable channel (`v2.0.N`): checks `version.json` (fallback: `/releases/latest`).
 * - Debug channel (`v1.0.N`): checks `version-debug.json` (fallback: latest `v1.*` pre-release).
 */
object GitHubUpdateChecker {

    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val manifestAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(VersionManifestDto::class.java)
    }
    private val releaseAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(GitHubLatestReleaseDto::class.java)
    }
    private val releaseListAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val listType = Types.newParameterizedType(List::class.java, GitHubLatestReleaseDto::class.java)
        SharedMoshi.instance.adapter<List<GitHubLatestReleaseDto>>(listType)
    }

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
     * Builds the raw.githubusercontent.com URL for the channel's root manifest
     * (`version.json` for Stable v2, `version-debug.json` for Debug v1).
     */
    fun buildRawVersionJsonUrl(
        repoSlug: String,
        branch: String = "main",
        channel: UpdateChannel = UpdateChannel.STABLE
    ): String {
        return "https://raw.githubusercontent.com/$repoSlug/$branch/${channel.manifestFileName}"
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
     * Parses a channel manifest (`version.json` or `version-debug.json`) into [GitHubReleaseInfo],
     * accepting both camelCase and snake_case field variants.
     */
    fun parseVersionManifestJson(
        rawJson: String,
        repoSlug: String,
        channel: UpdateChannel = UpdateChannel.STABLE
    ): Result<GitHubReleaseInfo> {
        return runCatching {
            val dto = manifestAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Could not parse ${channel.manifestFileName} manifest.")
            val versionCode = (dto.versionCode ?: dto.version_code)?.takeIf { it > 0 }
            val versionName = firstNonBlank(dto.versionName, dto.version_name).orEmpty()
            val rawTag = firstNonBlank(dto.tagName, dto.tag_name).orEmpty()
            val resolvedChannel = dto.channel?.let { UpdateChannel.fromId(it) } ?: channel
            val tag = when {
                rawTag.isNotEmpty() -> rawTag
                versionName.isNotEmpty() -> if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName"
                versionCode != null -> if (resolvedChannel == UpdateChannel.DEBUG) "v1.0.$versionCode" else "v2.0.$versionCode"
                else -> throw IllegalArgumentException("${channel.manifestFileName} is missing versionCode and versionName.")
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

            val defaultApkName = if (resolvedChannel == UpdateChannel.DEBUG) {
                "PeriodTimer-Debug-$tag.apk"
            } else {
                "PeriodTimer-$tag.apk"
            }
            val derivedFileName = explicitFileName ?: (
                apkUrl?.substringAfterLast('/')?.substringBefore('?')?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                    ?: defaultApkName
                )

            val titlePrefix = if (resolvedChannel == UpdateChannel.DEBUG) "Period Timer Debug" else "Period Timer"
            GitHubReleaseInfo(
                tagName = tag,
                title = "$titlePrefix $tag",
                releaseNotes = rawNotes,
                publishedAt = rawPublished,
                htmlUrl = releaseUrl,
                apkDownloadUrl = apkUrl,
                apkFileName = derivedFileName,
                remoteVersionCode = versionCode,
                sourceLabel = resolvedChannel.manifestFileName,
                channel = resolvedChannel
            )
        }
    }

    /**
     * Parses a GitHub `/releases/latest` or `/releases/tags/{tag}` JSON response into [GitHubReleaseInfo].
     */
    fun parseLatestReleaseJson(
        rawJson: String,
        channel: UpdateChannel = UpdateChannel.STABLE
    ): Result<GitHubReleaseInfo> {
        return runCatching {
            val dto = releaseAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Could not parse GitHub release response.")
            releaseDtoToInfo(dto, channel)
        }
    }

    /**
     * Parses a GitHub `/releases` array JSON and picks the newest release matching [channel]
     * (for DEBUG: newest non-draft pre-release / v1.* tag; for STABLE: newest non-draft, non-prerelease / v2.* tag).
     */
    fun parseReleasesListJson(
        rawJson: String,
        channel: UpdateChannel
    ): Result<GitHubReleaseInfo> {
        return runCatching {
            val list = releaseListAdapter.fromJson(rawJson).orEmpty()
            val matching = list.firstOrNull { dto ->
                if (dto.draft == true) return@firstOrNull false
                val tag = dto.tag_name.orEmpty().trim()
                if (tag.isEmpty()) return@firstOrNull false
                when (channel) {
                    UpdateChannel.DEBUG -> dto.prerelease == true || tag.startsWith("v1.", ignoreCase = true)
                    UpdateChannel.STABLE -> dto.prerelease != true && !tag.startsWith("v1.", ignoreCase = true)
                }
            } ?: throw IllegalArgumentException("No published ${channel.displayLabel} release found.")
            releaseDtoToInfo(matching, channel)
        }
    }

    private fun releaseDtoToInfo(
        dto: GitHubLatestReleaseDto,
        channel: UpdateChannel
    ): GitHubReleaseInfo {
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

        return GitHubReleaseInfo(
            tagName = tag,
            title = title,
            releaseNotes = body,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkAsset?.browser_download_url?.trim(),
            apkFileName = apkAsset?.name?.trim(),
            remoteVersionCode = null,
            sourceLabel = "GitHub Releases API",
            channel = channel
        )
    }

    /**
     * Checks for updates synchronously (call on Dispatchers.IO) strictly within [channel].
     * Tries the channel's raw manifest (`version-debug.json` or `version.json`) first and falls back
     * to GitHub Releases API filtered to the same channel if the manifest is missing or incomplete.
     */
    fun checkLatestRelease(
        rawRepoInput: String,
        currentVersionName: String,
        currentVersionCode: Int,
        channel: UpdateChannel = UpdateChannel.STABLE
    ): UpdateCheckResult {
        val slug = normalizeRepoSlug(rawRepoInput)
            ?: return UpdateCheckResult.Error("Invalid GitHub repository configuration.")

        val installedLabel = "v${currentVersionName.removePrefix("v")}"

        // 1. Primary: channel-specific raw manifest (no API rate limit, exact versionCode)
        val rawManifestOutcome = fetchRawVersionManifest(slug, channel)
        if (rawManifestOutcome != null) {
            val enrichedRelease = if (rawManifestOutcome.apkDownloadUrl.isNullOrBlank()) {
                val releaseAsset = fetchReleaseByTagOrChannel(slug, rawManifestOutcome.tagName, channel)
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

        // 2. Fallback: GitHub Releases API filtered by channel
        return checkViaReleasesApi(
            slug = slug,
            installedLabel = installedLabel,
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            channel = channel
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

    private fun fetchRawVersionManifest(slug: String, channel: UpdateChannel): GitHubReleaseInfo? {
        for (branch in listOf("main", "master")) {
            val endpoint = "${buildRawVersionJsonUrl(slug, branch, channel)}?t=${System.currentTimeMillis()}"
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
                    val parsed = parseVersionManifestJson(body, slug, channel).getOrNull()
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

    private fun fetchReleaseByTagOrChannel(
        slug: String,
        tagName: String,
        channel: UpdateChannel
    ): GitHubReleaseInfo? {
        val tagEndpoint = "https://api.github.com/repos/$slug/releases/tags/$tagName"
        fetchSingleRelease(tagEndpoint, channel)?.let { if (!it.apkDownloadUrl.isNullOrBlank()) return it }
        return if (channel == UpdateChannel.STABLE) {
            fetchSingleRelease("https://api.github.com/repos/$slug/releases/latest", channel)
        } else {
            fetchChannelReleaseFromList("https://api.github.com/repos/$slug/releases?per_page=15", channel)
        }
    }

    private fun fetchSingleRelease(endpoint: String, channel: UpdateChannel): GitHubReleaseInfo? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PeriodTimer-Android")
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseLatestReleaseJson(body, channel).getOrNull()
            } else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchChannelReleaseFromList(endpoint: String, channel: UpdateChannel): GitHubReleaseInfo? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PeriodTimer-Android")
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseReleasesListJson(body, channel).getOrNull()
            } else null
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
        currentVersionCode: Int,
        channel: UpdateChannel
    ): UpdateCheckResult {
        val endpoint = if (channel == UpdateChannel.DEBUG) {
            "https://api.github.com/repos/$slug/releases?per_page=15"
        } else {
            "https://api.github.com/repos/$slug/releases/latest"
        }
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
                    val parsedResult = if (channel == UpdateChannel.DEBUG) {
                        parseReleasesListJson(body, channel)
                    } else {
                        parseLatestReleaseJson(body, channel)
                    }
                    val parsed = parsedResult.getOrElse { err ->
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
                404 -> UpdateCheckResult.Error("No published ${channel.displayLabel} release found for \"$slug\".")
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
