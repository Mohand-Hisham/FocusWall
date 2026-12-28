package com.focuswall.engine

import java.net.IDN
import java.net.URLDecoder

/** [full] is host + path + query, lower case and percent-decoded. */
data class ParsedUrl(val host: String, val full: String)

object Urls {
    private val directionMarks = Regex("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]")
    private val scheme = Regex("^[a-z][a-z0-9+.-]*:")
    private val hostPattern = Regex("^([a-z0-9_]([a-z0-9_-]*[a-z0-9_])?\\.)+[a-z0-9-]{2,}$")
    private val ipPattern = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /** Parses the text of an address bar. Returns null for searches, hints and internal pages. */
    fun parse(raw: String?): ParsedUrl? {
        var text = raw?.replace(directionMarks, "")?.trim()?.lowercase() ?: return null
        if (text.isEmpty() || text.length > 4096) return null
        when {
            text.startsWith("https://") -> text = text.removePrefix("https://")
            text.startsWith("http://") -> text = text.removePrefix("http://")
            text.contains("://") -> return null
            scheme.containsMatchIn(text) && !text.substringAfter(':').first1().isDigit() -> return null
        }
        val authority = text.takeWhile { it != '/' && it != '?' && it != '#' }
        if (authority.any { it.isWhitespace() }) return null
        val rest = text.substring(authority.length)
        val unicodeHost = authority.substringAfterLast('@').substringBefore(':').trimEnd('.')
        val ascii = runCatching { IDN.toASCII(unicodeHost, IDN.ALLOW_UNASSIGNED).lowercase() }.getOrNull() ?: return null
        if (!hostPattern.matches(ascii) && !ipPattern.matches(ascii)) return null
        val host = ascii.removePrefix("www.")
        val decoded = runCatching { URLDecoder.decode(rest, "UTF-8") }.getOrDefault(rest).lowercase()
        return ParsedUrl(host, host + decoded)
    }

    private fun String.first1(): Char = firstOrNull() ?: ' '

    /** Turns user input such as "https://www.Example.com/" into "example.com". A path is kept: "example.com/shorts". */
    fun normalizeWebsite(input: String): String? {
        val parsed = parse(input) ?: return null
        return parsed.full.substringBefore('#').trimEnd('/').takeIf { it.isNotEmpty() }
    }

    fun normalizeKeyword(input: String): String? = input.trim().lowercase().takeIf { it.isNotEmpty() }

    /** True for the domain itself and all its subdomains; with a path, for everything below that path. */
    fun matchesWebsite(url: ParsedUrl, website: String): Boolean {
        val domain = website.substringBefore('/')
        if (url.host != domain && !url.host.endsWith(".$domain")) return false
        val path = website.substring(domain.length)
        if (path.isEmpty()) return true
        val actual = url.full.substring(url.host.length)
        return actual == path || (actual.startsWith(path) && actual[path.length] in "/?#&")
    }

    fun matchesKeyword(url: ParsedUrl, keyword: String): Boolean = url.full.contains(keyword)
}

/** A compact, immutable set of domains; a host matches when it or any parent domain is in the set. */
class DomainSet private constructor(private val hashes: LongArray) {
    val size: Int get() = hashes.size

    fun matches(host: String): Boolean {
        var part = host
        while (part.contains('.')) {
            if (hashes.binarySearch(hash(part)) >= 0) return true
            part = part.substringAfter('.')
        }
        return false
    }

    companion object {
        val EMPTY = DomainSet(LongArray(0))

        fun of(domains: Sequence<String>): DomainSet {
            var values = LongArray(1024)
            var count = 0
            for (domain in domains) {
                if (domain.isBlank()) continue
                if (count == values.size) values = values.copyOf(count * 2)
                values[count++] = hash(domain.trim())
            }
            return DomainSet(values.copyOf(count).also { it.sort() })
        }

        private fun hash(text: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (c in text) h = (h xor c.code.toLong()) * 0x100000001b3L
            return h
        }
    }
}
