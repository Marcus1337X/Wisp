package app.wisp.browser

import java.net.URLEncoder

private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
private val port = Regex("^[^/?#\\s:]+:[0-9]+(?:[/?#]|$)")

fun addressTarget(input: String): String {
    val text = input.trim()
    if (text.startsWith("https://", true)) return "https://" + text.substring(8)
    if (text.startsWith("http://", true)) return "http://" + text.substring(7)
    if (port.containsMatchIn(text)) return "https://$text"
    // Leave explicit protocols to the HTTP(S) validator, never send them to search.
    if (scheme.containsMatchIn(text) || text.startsWith('/')) return text
    val host = text.takeWhile { it !in "/?#" }
    if (host.none { it.isWhitespace() } &&
        (host.equals("localhost", true) || '.' in host || host.startsWith('[') ||
            '@' in host || '/' in text || '\\' in text)) return "https://$text"
    return "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8")
}
