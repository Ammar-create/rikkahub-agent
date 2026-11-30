package me.rerere.rikkahub.ui.components.message.tools

/**
 * Lightweight streaming partial-JSON string field extractor.
 *
 * Extracts the string value of top-level [key] even while [rawJson] is still streaming
 * (unterminated string / missing closing brace). When [maxLines] is provided, scanning
 * stops immediately once [maxLines] lines have been collected — keeping per-token work
 * O(1) on large file writes so Compose summary boxes don't lag on low-RAM tablets.
 */
internal fun extractStreamingJsonString(
    rawJson: String,
    key: String,
    maxLines: Int? = null,
): String? {
    if (rawJson.isEmpty()) return null
    val keyToken = "\"$key\""
    var searchFrom = 0
    while (searchFrom < rawJson.length) {
        val keyIdx = rawJson.indexOf(keyToken, startIndex = searchFrom)
        if (keyIdx < 0) return null

        var i = keyIdx + keyToken.length
        while (i < rawJson.length && rawJson[i].isWhitespace()) i++
        if (i >= rawJson.length || rawJson[i] != ':') {
            searchFrom = keyIdx + keyToken.length
            continue
        }
        i++ // skip ':'
        while (i < rawJson.length && rawJson[i].isWhitespace()) i++
        if (i >= rawJson.length || rawJson[i] != '"') {
            searchFrom = keyIdx + keyToken.length
            continue
        }
        i++ // skip opening '"'

        val sb = StringBuilder()
        var lineCount = 1
        while (i < rawJson.length) {
            val c = rawJson[i]
            if (c == '"') {
                return sb.toString()
            }
            if (c == '\\') {
                if (i + 1 >= rawJson.length) break
                val esc = rawJson[i + 1]
                when (esc) {
                    'n' -> {
                        if (maxLines != null && lineCount >= maxLines) {
                            return sb.toString()
                        }
                        sb.append('\n')
                        lineCount++
                        i += 2
                    }
                    'r' -> {
                        i += 2
                    }
                    't' -> {
                        sb.append('\t')
                        i += 2
                    }
                    '"' -> {
                        sb.append('"')
                        i += 2
                    }
                    '\\' -> {
                        sb.append('\\')
                        i += 2
                    }
                    '/' -> {
                        sb.append('/')
                        i += 2
                    }
                    'b' -> {
                        sb.append('\b')
                        i += 2
                    }
                    'u' -> {
                        if (i + 5 < rawJson.length) {
                            val hex = rawJson.substring(i + 2, i + 6)
                            val codePoint = hex.toIntOrNull(16)
                            if (codePoint != null) {
                                sb.append(codePoint.toChar())
                                i += 6
                            } else {
                                i += 2
                            }
                        } else {
                            break
                        }
                    }
                    else -> {
                        sb.append(esc)
                        i += 2
                    }
                }
            } else {
                if (c == '\n') {
                    if (maxLines != null && lineCount >= maxLines) {
                        return sb.toString()
                    }
                    lineCount++
                }
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
    return null
}
