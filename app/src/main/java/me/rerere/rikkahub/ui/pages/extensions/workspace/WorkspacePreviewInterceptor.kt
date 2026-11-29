package me.rerere.rikkahub.ui.pages.extensions.workspace

import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder

internal const val WORKSPACE_PREVIEW_HOST = "workspace-preview.local"
internal const val WORKSPACE_PREVIEW_ORIGIN = "https://$WORKSPACE_PREVIEW_HOST/"

/**
 * Sandboxed local asset interceptor for WebView previews of workspace HTML/SVG files.
 *
 * Serves relative CSS, JS, SVG, images, fonts, and JSON directly from [workspaceRootDir]
 * while strictly blocking path traversal outside [workspaceRootDir].
 */
internal object WorkspacePreviewInterceptor {
    fun baseUrlForPath(relativePath: String): String {
        val clean = relativePath.replace('\\', '/').trimStart('/')
        val parentDir = clean.substringBeforeLast('/', "")
        return if (parentDir.isBlank()) {
            WORKSPACE_PREVIEW_ORIGIN
        } else {
            "$WORKSPACE_PREVIEW_ORIGIN$parentDir/"
        }
    }

    fun intercept(
        workspaceRootDir: File?,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val root = workspaceRootDir ?: return null
        val uri = request.url ?: return null
        if (!uri.host.equals(WORKSPACE_PREVIEW_HOST, ignoreCase = true)) return null

        val rawPath = uri.encodedPath?.trimStart('/').orEmpty()
        if (rawPath.isBlank()) return null
        val decodedPath = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)

        val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { File(canonicalRoot, decodedPath).canonicalFile }.getOrNull() ?: return null
        if (!target.path.startsWith(canonicalRoot.path + File.separator) && target != canonicalRoot) {
            return null
        }
        if (!target.exists() || !target.isFile) return null

        val mime = guessMimeType(target.name)
        val encoding = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("svg")) {
            "UTF-8"
        } else {
            null
        }
        return runCatching {
            WebResourceResponse(
                mime,
                encoding,
                200,
                "OK",
                mapOf("Access-Control-Allow-Origin" to "*"),
                FileInputStream(target),
            )
        }.getOrNull()
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs", "cjs" -> "application/javascript"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "ico" -> "image/x-icon"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "wasm" -> "application/wasm"
            "txt", "md" -> "text/plain"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }
}
