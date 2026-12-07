package ru.local.dictation

import android.content.Context
import java.util.Locale

object AutoCorrect {

    private const val PREF = "autocorrect"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE).getBoolean(PREF, true)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF, value).apply()
    }

    private val words: Map<String, String> = mapOf(
        "докер" to "Docker",
        "докерс" to "Docker",
        "кубернейтес" to "Kubernetes",
        "кубернетес" to "Kubernetes",
        "кубернетис" to "Kubernetes",
        "гитхаб" to "GitHub",
        "гитхап" to "GitHub",
        "гидхаб" to "GitHub",
        "гитоп" to "GitHub",
        "гитлаб" to "GitLab",
        "гит" to "Git",
        "нпм" to "npm",
        "инсталл" to "install",
        "инстал" to "install",
        "нода" to "Node.js",
        "ноджейс" to "Node.js",
        "питон" to "Python",
        "пайтон" to "Python",
        "джава" to "Java",
        "котлин" to "Kotlin",
        "свифт" to "Swift",
        "реакт" to "React",
        "ангуляр" to "Angular",
        "вью" to "Vue",
        "тайпскрипт" to "TypeScript",
        "джаваскрипт" to "JavaScript",
        "бэкенд" to "backend",
        "бекенд" to "backend",
        "фронтенд" to "frontend",
        "фронтэнд" to "frontend",
        "деплой" to "deploy",
        "коммит" to "commit",
        "мердж" to "merge",
        "бранч" to "branch",
        "пулреквест" to "pull request",
        "полреквест" to "pull request",
        "билд" to "build",
        "релиз" to "release",
        "пайплайн" to "pipeline",
        "джира" to "Jira",
        "конфлюенс" to "Confluence",
        "слэк" to "Slack",
        "фигма" to "Figma",
        "постман" to "Postman",
        "сваггер" to "Swagger",
        "графкуэль" to "GraphQL",
        "апи" to "API",
        "сдк" to "SDK",
        "джейсон" to "JSON",
        "постгрес" to "PostgreSQL",
        "постгресс" to "PostgreSQL",
        "мускул" to "MySQL",
        "майэскуэл" to "MySQL",
        "редис" to "Redis",
        "кафка" to "Kafka",
        "нжинкс" to "Nginx",
        "линукс" to "Linux",
        "убунту" to "Ubuntu",
        "виндовс" to "Windows",
        "макос" to "macOS",
        "андроид" to "Android",
        "айос" to "iOS",
        "джетбрейнс" to "JetBrains",
        "градл" to "Gradle",
        "мавен" to "Maven",
        "вебхук" to "webhook",
        "крон" to "cron",
        "виртуалка" to "VM",
        "впн" to "VPN",
        "днс" to "DNS",
        "урл" to "URL",
        "куки" to "cookie",
        "кэш" to "cache",
        "токен" to "token",
        "баг" to "bug",
        "фича" to "feature",
        "хотфикс" to "hotfix",
        "спринт" to "sprint",
        "бэклог" to "backlog",
        "телеграм" to "Telegram",
        "телеграмм" to "Telegram",
        "телега" to "Telegram",
        "вотсап" to "WhatsApp",
        "ватсап" to "WhatsApp",
        "инстаграм" to "Instagram",
        "инста" to "Instagram",
        "тикток" to "TikTok",
        "ютуб" to "YouTube",
        "ютьюб" to "YouTube",
        "нетфликс" to "Netflix",
        "спотифай" to "Spotify",
        "дискорд" to "Discord",
        "зум" to "Zoom",
        "гугл" to "Google",
        "хром" to "Chrome",
        "сафари" to "Safari",
        "файрфокс" to "Firefox",
        "айфон" to "iPhone",
        "макбук" to "MacBook",
        "эйрподс" to "AirPods",
        "самсунг" to "Samsung",
        "сяоми" to "Xiaomi",
        "плейстейшн" to "PlayStation",
        "стим" to "Steam",
        "чатгпт" to "ChatGPT",
        "гигачат" to "GigaChat",
        "дипсик" to "DeepSeek",
        "опенэйай" to "OpenAI",
        "клод" to "Claude",
        "джемини" to "Gemini",
        "копайлот" to "Copilot",
        "эксель" to "Excel",
        "ворд" to "Word",
        "пауэрпоинт" to "PowerPoint",
        "вайфай" to "Wi-Fi",
        "блютус" to "Bluetooth",
        "блютуз" to "Bluetooth",
        "юсб" to "USB",
        "имейл" to "email",
        "емейл" to "email",
        "дarker" to "Docker",
        "darker" to "Docker",
        "gitop" to "GitHub",
        "githab" to "GitHub",
        "githubb" to "GitHub",
        "telegam" to "Telegram",
        "instgram" to "Instagram",
        "whatsap" to "WhatsApp",
        "youtube" to "YouTube",
        "spotify" to "Spotify",
    )

    private val phrases: Map<String, String> = mapOf(
        "пол реквест" to "pull request",
        "пул реквест" to "pull request",
        "пулл реквест" to "pull request",
        "пул риквест" to "pull request",
        "пол риквест" to "pull request",
        "pool request" to "pull request",
        "pole request" to "pull request",
        "pull request" to "pull request",
        "код ревью" to "code review",
        "код ревью" to "code review",
        "докер компоуз" to "docker compose",
        "докер композ" to "docker compose",
        "нод джей эс" to "Node.js",
        "пакет джейсон" to "package.json",
        "пакет дот джейсон" to "package.json",
        "package dot json" to "package.json",
        "package json" to "package.json",
        "гит хаб" to "GitHub",
        "ги тхаб" to "GitHub",
        "ги тхап" to "GitHub",
        "гитхаб" to "GitHub",
        "гит лаб" to "GitLab",
        "вс код" to "VS Code",
        "ви эс код" to "VS Code",
        "вижуал студио" to "Visual Studio",
        "визуал студио" to "Visual Studio",
        "докер фaйл" to "Dockerfile",
        "докер файл" to "Dockerfile",
        "пул реквест" to "pull request",
        "мердж реквест" to "merge request",
        "мерж реквест" to "merge request",
    )

    private val canonical: List<String> by lazy {
        (words.values + phrases.values)
            .filter { s -> s.all { it.code < 128 } }
            .distinct()
    }

    private val knownLower: Map<String, String> by lazy {
        canonical.associateBy { it.lowercase(Locale.ROOT) }
    }

    fun apply(text: String): String {
        if (text.isBlank()) return text
        val tokens = ArrayList<IntArray>()
        for (m in WORD.findAll(text)) {
            var start = m.range.first
            var end = m.range.last
            while (end > start && text[end] in ".,;:!?…»\"'") end--
            tokens.add(intArrayOf(start, end))
        }
        if (tokens.isEmpty()) return text

        val sb = StringBuilder(text.length + 32)
        var copied = 0
        var i = 0
        while (i < tokens.size) {
            val match = matchAt(text, tokens, i)
            if (match == null) {
                i++
                continue
            }
            val start = tokens[i][0]
            val end = tokens[i + match.first - 1][1]
            sb.append(text, copied, start)
            sb.append(match.second)
            copied = end + 1
            i += match.first
        }
        sb.append(text, copied, text.length)
        return sb.toString()
    }

    private fun matchAt(text: String, tokens: List<IntArray>, i: Int): Pair<Int, String>? {
        var n = minOf(3, tokens.size - i)
        while (n >= 2) {
            if (contiguous(text, tokens, i, n)) {
                val key = normalize(text.substring(tokens[i][0], tokens[i + n - 1][1] + 1))
                phrases[key]?.let { return n to it }
            }
            n--
        }

        val start = tokens[i][0]
        val end = tokens[i][1]
        val raw = text.substring(start, end + 1)
        val key = normalize(raw)
        words[key]?.let { return 1 to it }

        if (n == 0) return null

        val lower = raw.lowercase(Locale.ROOT)
        knownLower[lower]?.let { return 1 to it }

        val fuzzy = fuzzyLatin(lower)
        if (fuzzy != null) return 1 to fuzzy

        return null
    }

    private fun contiguous(text: String, tokens: List<IntArray>, i: Int, n: Int): Boolean {
        for (k in 0 until n - 1) {
            val gap = text.substring(tokens[i + k][1] + 1, tokens[i + k + 1][0])
            if (gap.any { it != ' ' && it != '\t' }) return false
        }
        return true
    }

    private fun normalize(s: String): String =
        s.lowercase(Locale.ROOT).replace('ё', 'е').trim()

    private fun fuzzyLatin(token: String): String? {
        if (token.length < 6) return null
        if (token.any { it !in 'a'..'z' }) return null
        var best: String? = null
        var bestDistance = 2
        for (term in canonical) {
            if (kotlin.math.abs(term.length - token.length) > 1) continue
            val d = distance(token, term.lowercase(Locale.ROOT), 1)
            if (d < bestDistance) {
                bestDistance = d
                best = term
                if (d == 1) break
            }
        }
        return if (bestDistance <= 1) best else null
    }

    private fun distance(a: String, b: String, cutoff: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > cutoff) return cutoff + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > cutoff) return cutoff + 1
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[b.length]
    }

    private val WORD = Regex("[A-Za-zА-Яа-яЁё0-9][A-Za-zА-Яа-яЁё0-9._#+\\-]*")
}