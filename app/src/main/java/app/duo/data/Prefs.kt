package app.duo.data

import android.content.Context
import app.duo.BuildConfig

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("duo", Context.MODE_PRIVATE)

    /** Holt den eigentlichen Schlüssel aus eingefügtem Text (z. B. mit Uhrzeit und Namen aus einem Messenger davor). */
    private fun clean(v: String): String {
        val t = v.trim()
        if (t.none { it.isWhitespace() }) return t
        return t.split(Regex("\\s+")).lastOrNull { it.length >= 16 && it.all { c -> c.isLetterOrDigit() || c in "-_." } }
            ?: t.filterNot { it.isWhitespace() }
    }

    private fun get(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) = sp.edit().putString(k, v).apply()

    var claudeKey: String get() = clean(get("ck", "")); set(v) = put("ck", v)
    var geminiKey: String get() = clean(get("gk", "")); set(v) = put("gk", v)
    var claudeModel: String get() = get("cm", "claude-sonnet-5-5"); set(v) = put("cm", v)
    var geminiModel: String get() = get("gm", "gemini-2.5-flash"); set(v) = put("gm", v)
    var repo: String get() = get("repo", BuildConfig.GITHUB_REPO).ifBlank { BuildConfig.GITHUB_REPO }; set(v) = put("repo", v)
    var maxRounds: Int get() = sp.getInt("rounds", 5); set(v) = sp.edit().putInt("rounds", v.coerceIn(1, 10)).apply()
    var githubToken: String get() = clean(get("gt", "")); set(v) = put("gt", v)
    var voiceOut: Boolean get() = sp.getBoolean("voice", true); set(v) = sp.edit().putBoolean("voice", v).apply()
    var voiceLoop: Boolean get() = sp.getBoolean("voiceloop", false); set(v) = sp.edit().putBoolean("voiceloop", v).apply()
    var webSearch: Boolean get() = sp.getBoolean("websearch", false); set(v) = sp.edit().putBoolean("websearch", v).apply()
    var autoMerge: Boolean get() = sp.getBoolean("automerge", false); set(v) = sp.edit().putBoolean("automerge", v).apply()
    var profilesJson: String get() = get("profiles", "[]"); set(v) = put("profiles", v)
    var lastChat: String get() = get("lastchat", ""); set(v) = put("lastchat", v)
    var lastProfile: String get() = get("lastprofile", "std"); set(v) = put("lastprofile", v)
    var judgeUrl: String get() = get("ju", "https://api.mistral.ai/v1/chat/completions"); set(v) = put("ju", v)
    var judgeKey: String get() = clean(get("jk", "")); set(v) = put("jk", v)
    var judgeModel: String get() = get("jm", "mistral-small-latest"); set(v) = put("jm", v)
    val hasJudge get() = judgeKey.isNotBlank() && judgeUrl.startsWith("http")
    var length: Int get() = sp.getInt("len", 1); set(v) = sp.edit().putInt("len", v.coerceIn(0, 2)).apply()
    var theme: Int get() = sp.getInt("theme", 1); set(v) = sp.edit().putInt("theme", v.coerceIn(0, 2)).apply()
    var judgeName: String get() = get("jn", "Mistral").ifBlank { "Mistral" }; set(v) = put("jn", v)
    /** 0 = dritte KI entscheidet nur bei Streit, 1 = sie diskutiert in jeder Runde mit. */
    var thirdMode: Int get() = sp.getInt("tm", 1); set(v) = sp.edit().putInt("tm", v.coerceIn(0, 1)).apply()
    var iconSpec: String get() = get("icon", ""); set(v) = put("icon", v)
    val hasKeys get() = claudeKey.isNotBlank() && geminiKey.isNotBlank()
}
