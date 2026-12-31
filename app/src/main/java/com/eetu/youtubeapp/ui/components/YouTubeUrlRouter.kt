package com.eetu.youtubeapp.ui.components

import java.net.URI

/**
 * Pure-Kotlin URL classification helpers for routing links between the Browse and Watch WebViews.
 */
object YouTubeUrlRouter {

    fun isWatchUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        val path = uri.path ?: ""
        if (host == "youtu.be") {
            return path.length > 1
        }
        if (!host.contains("youtube.com")) return false
        if (path.startsWith("/shorts")) return false
        if (path == "/watch" || path.startsWith("/watch/")) {
            return hasQueryParam(uri.rawQuery, "v")
        }
        return hasQueryParam(uri.rawQuery, "v")
    }

    fun isBrowseUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        if (!host.contains("youtube.com")) return false
        if (isWatchUrl(rawUrl)) return false
        val path = uri.path ?: ""
        return path.isEmpty() || path == "/" || path == "/index" ||
            path.startsWith("/results") || path.startsWith("/@") ||
            path.startsWith("/channel/") || path.startsWith("/c/") ||
            path.startsWith("/user/") || path.startsWith("/feed/") ||
            path.startsWith("/playlist") || path.startsWith("/shorts") ||
            path.startsWith("/gaming") || path.startsWith("/podcasts")
    }

    fun isHomeUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        if (!host.contains("youtube.com")) return false
        if (hasQueryParam(uri.rawQuery, "v")) return false
        val path = uri.path ?: ""
        return path.isEmpty() || path == "/" || path == "/index"
    }

    fun isAccountAuthUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return rawUrl.contains("accounts.google.com") ||
            rawUrl.contains("accounts.youtube.com") ||
            rawUrl.contains("channel_switcher") ||
            rawUrl.contains("/signin") ||
            rawUrl.contains("SetSID")
    }

    fun isPostSwitchLandingUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank() || isAccountAuthUrl(rawUrl)) return false
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        if (!host.contains("youtube.com")) return false
        val path = uri.path ?: ""
        return path.startsWith("/select_site") || path.startsWith("/account") ||
            path.startsWith("/feed/you") || path.startsWith("/feed/library")
    }

    private fun hasQueryParam(rawQuery: String?, name: String): Boolean {
        if (rawQuery.isNullOrEmpty()) return false
        return rawQuery.split('&').any { part ->
            val eqIdx = part.indexOf('=')
            val key = if (eqIdx >= 0) part.substring(0, eqIdx) else part
            val value = if (eqIdx >= 0) part.substring(eqIdx + 1) else ""
            key == name && value.isNotEmpty()
        }
    }
}
