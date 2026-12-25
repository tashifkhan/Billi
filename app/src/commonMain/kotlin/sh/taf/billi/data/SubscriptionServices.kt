package sh.taf.billi.data

/**
 * Services that only bill as a subscription. A card statement runs the name
 * together and cuts it short ("ANTHROPICCLAUDESUB", "OPENAICHATGPTSUBSCR"), so
 * [tokens] match anywhere in the squashed name. Words that also turn up inside
 * other names go in [exact].
 *
 * A match only makes a suggestion. The user still confirms it. Shops that also
 * sell one-off things (Google Play, Apple, Amazon) don't belong here.
 */
enum class SubscriptionService(
    val displayName: String,
    private val tokens: List<String> = emptyList(),
    private val exact: List<String> = emptyList(),
) {
    CLAUDE("Claude", listOf("claudesub", "claudeai", "anthropicclaude"), listOf("claude")),
    CHATGPT("ChatGPT", listOf("chatgpt")),
    OPENCODE("OpenCode", listOf("opencode")),
    CURSOR("Cursor", listOf("cursorai"), listOf("cursor")),
    GITHUB("GitHub", listOf("githubcopilot"), listOf("github", "githubinc")),
    MIDJOURNEY("Midjourney", listOf("midjourney")),
    PERPLEXITY("Perplexity", listOf("perplexity")),
    NOTION("Notion", listOf("notionlabs"), listOf("notion", "notionso")),
    FIGMA("Figma", exact = listOf("figma", "figmainc")),
    CANVA("Canva", listOf("canvapro"), listOf("canva")),
    ADOBE("Adobe", listOf("adobesystems"), listOf("adobe", "adobecom")),
    LASTPASS("LastPass", listOf("lastpass")),
    NETFLIX("Netflix", listOf("netflix")),
    SPOTIFY("Spotify", listOf("spotify")),
    YOUTUBE_PREMIUM("YouTube Premium", listOf("youtubepremium", "youtubemusic")),
    HOTSTAR("JioHotstar", listOf("hotstar")),
    SONYLIV("SonyLIV", listOf("sonyliv")),
    ZEE5("ZEE5", listOf("zee5")),
    PRIME("Amazon Prime", listOf("amazonprime", "primevideo")),
    APPLE_MUSIC("Apple Music", listOf("applemusic")),
    ICLOUD("iCloud+", listOf("icloud")),
    GOOGLE_ONE("Google One", listOf("googleone")),
    AUDIBLE("Audible", listOf("audible")),
    DUOLINGO("Duolingo", listOf("duolingo")),
    LINKEDIN("LinkedIn Premium", listOf("linkedinpre"));

    companion object {
        fun find(merchant: String): SubscriptionService? {
            val key = SubscriptionDetector.merchantKey(merchant)
            if (key.isEmpty()) return null
            return entries.firstOrNull { s -> key in s.exact || s.tokens.any { it in key } }
        }

        /**
         * "Claude" for "Anthropicclaudesub". Only for a name that is one run-together
         * word, the way a bank prints it, so a name the user typed stays as it is.
         */
        fun tidyName(merchant: String): String {
            val name = merchant.trim()
            return if (name.any { it.isWhitespace() }) name else find(name)?.displayName ?: name
        }
    }
}
