package com.umc.presentation.notice.write

import java.util.Locale

/** 마커 앞 연속 백슬래시가 홀수 개일 때만 해당 마커가 이스케이프되어 있다. */
internal fun isMarkdownEscaped(text: String, at: Int): Boolean {
    var i = at - 1
    while (i >= 0 && text[i] == '\\') i--
    return (at - 1 - i) % 2 == 1
}

internal fun Regex.findUnescaped(text: String, from: Int = 0): MatchResult? {
    var cursor = from
    while (cursor <= text.length) {
        val match = find(text, cursor) ?: return null
        if (!isMarkdownEscaped(text, match.range.first)) return match
        cursor = match.range.first + 1
    }
    return null
}

// 백슬래시는 반드시 다음 문자와 함께 소비해야 닫는 마커로 되돌아가는 오파싱을 막는다.
internal val MARKDOWN_CODE_REGEX = Regex("""`((?:\\.|[^\\`\n])++)`""")
internal val MARKDOWN_LINK_REGEX = Regex("""\[((?:\\.|[^\\\]\n])++)\]\(((?:\\.|[^\\)\n])++)\)""")

internal fun markdownCodeRanges(text: String): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var cursor = 0
    while (cursor < text.length) {
        val match = MARKDOWN_CODE_REGEX.findUnescaped(text, cursor) ?: break
        ranges += match.range
        cursor = match.range.last + 1
    }
    return ranges
}

internal fun unescapeMarkdownText(text: String, inCode: Boolean = false): String = buildString(text.length) {
    var i = 0
    while (i < text.length) {
        if (text[i] == '\\' && i + 1 < text.length && (inCode || text[i + 1] in MARKDOWN_ESCAPABLE_CHARS)) i++
        append(text[i++])
    }
}

/** iOS 스펙 기준 일반 텍스트에서 백슬래시 이스케이프 해제 대상 15자 */
internal val MARKDOWN_ESCAPABLE_CHARS: Set<Char> = setOf(
    '\\', '*', '_', '[', ']', '(', ')', '~', '`', '<', '>', '#', '-', '.', '–',
)

/** 읽기 전용 렌더링 전 개행·Zero-Width Space·레거시 공백 마커를 정규화한다 */
internal fun preprocessForReadOnly(raw: String): String =
    normalizeLegacyWhitespaceMarkers(
        raw.replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\u200B", ""),
    )

/**
 * 과거 저장된 `**일시: **`, `** **`, `~~취소 ~~`, `~~ ~~`처럼
 * 마커 안쪽에 공백이 붙은 레거시 표현을 파싱 전에 마커 바깥으로 분리한다.
 * 단독 `*`/`_`는 일반 문장 훼손을 막기 위해 정규화하지 않는다.
 */
internal fun normalizeLegacyWhitespaceMarkers(text: String): String {
    val result = StringBuilder(text.length)
    var cursor = 0
    markdownCodeRanges(text).forEach { code ->
        result.append(normalizeLegacyPlainSegment(text.substring(cursor, code.first)))
        result.append(text, code.first, code.last + 1)
        cursor = code.last + 1
    }
    result.append(normalizeLegacyPlainSegment(text.substring(cursor)))
    return result.toString()
}

private fun normalizeLegacyPlainSegment(text: String): String {
    fun normalize(source: String, marker: String): String {
        val output = StringBuilder(source.length)
        var copied = 0
        var search = 0
        while (search < source.length) {
            val open = source.indexOf(marker, search)
            if (open < 0) break
            search = open + marker.length
            val boldRun = marker == "**" && (source.getOrNull(open - 1) == '*' || source.getOrNull(search) == '*')
            if (isMarkdownEscaped(source, open) || boldRun) continue
            var close = search
            while (close < source.length && source[close] != '\n') {
                if (source[close] == '\\' && close + 1 < source.length && source[close + 1] != '\n') close += 2
                else if (source.startsWith(marker, close)) break
                else close++
            }
            if (close >= source.length || source[close] == '\n' || close == search) continue
            if (marker == "**" && source.getOrNull(close + marker.length) == '*') continue
            output.append(source, copied, open)
            output.append(relocateEdgeSpaces(source.substring(search, close), marker))
            copied = close + marker.length
            search = copied
        }
        output.append(source, copied, source.length)
        return output.toString()
    }
    // 반복 정규식 대신 순차 탐색해 긴 본문에서도 JVM 스택을 소모하지 않는다.
    return normalize(normalize(text, "**"), "~~")
}

private fun relocateEdgeSpaces(inner: String, marker: String): String {
    val leadingCount = inner.takeWhile { it == ' ' || it == '\t' }.length
    val trailingCount = inner.takeLastWhile { it == ' ' || it == '\t' }.length
    if (leadingCount == 0 && trailingCount == 0) return "$marker$inner$marker"

    val trimmed = inner.trim(' ', '\t')
    if (trimmed.isEmpty()) return inner

    val leading = inner.substring(0, leadingCount)
    val trailing = inner.substring(inner.length - trailingCount)
    return "$leading$marker$trimmed$marker$trailing"
}

/** 링크 URL 내부의 `\)`, `\\` 이스케이프를 해제한다 */
internal fun unescapeLinkUrl(rawUrl: String): String {
    if ('\\' !in rawUrl) return rawUrl
    val sb = StringBuilder(rawUrl.length)
    var i = 0
    while (i < rawUrl.length) {
        if (rawUrl[i] == '\\' && i + 1 < rawUrl.length && (rawUrl[i + 1] == ')' || rawUrl[i + 1] == '\\')) {
            sb.append(rawUrl[i + 1])
            i += 2
        } else {
            sb.append(rawUrl[i])
            i++
        }
    }
    return sb.toString()
}

/** 허용 스킴(`https`, `http`, `mailto`, `tel`, 대소문자 무관)만 링크로 인정한다 */
internal fun isAllowedLinkScheme(url: String): Boolean {
    val trimmed = url.trim()
    val colonIndex = trimmed.indexOf(':')
    if (colonIndex <= 0) return false
    val scheme = trimmed.substring(0, colonIndex).lowercase(Locale.ROOT)
    return scheme in ALLOWED_LINK_SCHEMES
}

/** 외부 실행에 넘길 때 스킴만 소문자로 바꾸고 경로·쿼리의 대소문자는 보존한다. */
internal fun normalizeLinkTarget(url: String): String? {
    val trimmed = url.trim()
    if (!isAllowedLinkScheme(trimmed)) return null
    val colon = trimmed.indexOf(':')
    return trimmed.substring(0, colon).lowercase(Locale.ROOT) + trimmed.substring(colon)
}

/** Plain URL 끝에 붙은 문장부호(`.`, `,`, `;`, `:`, `!`, `?` 및 짝 없는 `)`)를 제거한다 */
internal fun trimTrailingUrlPunctuation(url: String): String {
    var end = url.length
    while (end > 0) {
        val last = url[end - 1]
        when {
            last in TRAILING_URL_PUNCTUATION -> end--
            last == ')' -> {
                val slice = url.substring(0, end)
                val openCount = slice.count { it == '(' }
                val closeCount = slice.count { it == ')' }
                if (closeCount > openCount) end-- else break
            }

            else -> break
        }
    }
    return url.substring(0, end)
}

private val ALLOWED_LINK_SCHEMES = setOf("https", "http", "mailto", "tel")
private val TRAILING_URL_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?')
internal val PLAIN_URL_REGEX = Regex("""https?://[^\s<>]+""", RegexOption.IGNORE_CASE)


internal val MARKDOWN_HIGHLIGHT_OPEN = Regex("""<mark(?:\s+color="[^"]*")?>""")

/** 짝이 깨져 화면에 드러날 수 있는 태그형 마커 */
internal val MARKDOWN_TAG_MARKER = Regex("""(?:<mark(?:\s+color="[^"]*")?>|</mark>|<u>|</u>)""")

/** 새 경계 마커가 직전 리터럴 백슬래시에 이스케이프되지 않도록 원문을 보존한다. */
internal fun appendMarkdownBoundary(output: StringBuilder, marker: String) {
    if (marker.isNotEmpty() && marker.first() in MARKDOWN_ESCAPABLE_CHARS &&
        isMarkdownEscaped(output.toString(), output.length)
    ) {
        output.append('\\')
    }
    output.append(marker)
}

/** 실제 줄 블록의 접두어. 목록 모양 리터럴의 escape 판정에도 같은 기준을 사용한다. */
internal fun markdownBlockPrefix(line: String): String = MarkdownBlock.at(line)?.prefix
    ?: if (line.startsWith("– ")) "– " else MARKDOWN_NUMBER_PREFIX.find(line)?.value.orEmpty()

/** 일반 줄에서 새로 생긴 블록 접두어만 보호한다. 반환값은 백슬래시를 넣을 원문 위치다. */
internal fun newMarkdownBlockEscapeAt(original: String, edited: String): Int? {
    if (markdownBlockPrefix(original).isNotEmpty() || markdownBlockPrefix(edited).isEmpty()) return null
    return MARKDOWN_NUMBER_PREFIX.find(edited)?.value?.let { it.length - 2 } ?: 0
}

private val MARKDOWN_NUMBER_PREFIX = Regex("""^\d+\. """)
