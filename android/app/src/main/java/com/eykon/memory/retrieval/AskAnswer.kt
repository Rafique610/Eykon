package com.eykon.memory.retrieval

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor

/** What a proof is: a typed or spoken note, or a moment in a video. */
enum class Kind { NOTE, VIDEO }

/**
 * One hit from one search channel (EYKO-151). [key] is what fusion merges on: a note's id, or a video and a 15 s slot of
 * it, so a frame and the words said at that moment become one proof. [whenText] is the moment in the phone's time zone.
 */
data class Proof(
    val key: String,
    val kind: Kind,
    val channel: String,
    val whenText: String,
    val text: String? = null,
    val videoId: String? = null,
    val atS: Double? = null,
    val framePath: String? = null,
    val quote: String? = null,
    /** The question's word stems this proof's texts contain (EYKO-177): more of them ranks first. */
    val matched: Set<String> = emptySet(),
    /** The stretch of the video a frame hit covers ([com.eykon.memory.video.SearchWindows]); null for other hits. */
    val startS: Double? = null,
    val endS: Double? = null,
)

/** The answer and the proofs behind it, best first. [found] is false when nothing passed its channel's cut-off. */
data class Answer(val found: Boolean, val text: String, val proofs: List<Proof>, val ms: Long = 0)

/**
 * The pure part of the one Ask screen (EYKO-151, with EYKO-23 fusion and EYKO-24 answer): no Android, no database.
 * Rules: an answer needs at least one hit from a deciding channel (a keyword hit in notes or video texts, or a frame
 * whose MobileCLIP score passes the measured cut-off of EYKO-138); meaning-only text hits help ranking but never decide
 * alone. Proofs are ordered first by how many different question words their texts contain (EYKO-177: a frame that
 * matches one word must not beat a transcript that holds all of them), then by RRF (k = 60, Phase 1) over the channels.
 * The answer is a template from the top proof; no proof, no answer.
 */
object AskAnswer {
    const val RRF_K = 60
    const val TOP = 5
    const val SLOT_S = 15.0
    const val NOT_FOUND = "I could not find that in your notes or videos."

    private val STOP = setOf(
        "the", "and", "are", "was", "were", "did", "does", "what", "where", "when", "who", "how", "why", "which", "that", "this",
        "there", "have", "has", "had", "for", "with", "from", "about", "into", "you", "your", "i", "me", "my", "mine", "our",
        "its", "it's", "is", "a", "an", "of", "in", "on", "at", "to", "do", "can", "could", "would", "should", "last", "see",
        "saw", "seen", "put", "left", "leave", "keep", "kept", "placed", "any", "some", "say", "said", "tell", "show", "find",
        "remember", "today", "yesterday", "they", "them", "their",
        // "what was happening / going on / being done": how the question is asked, not what it is about
        "happen", "happens", "happened", "happening", "going", "doing", "done",
    )

    /** The question's content words (lower case, 3+ letters, no question words): what a keyword hit must contain. */
    fun contentWords(question: String): List<String> =
        question.lowercase().split(Regex("[^a-z0-9']+")).map { it.trim('\'') }.filter { it.length > 2 && it !in STOP }.distinct()

    /**
     * A crude English stem so "losing" finds "lose", "selling" finds "sell", "keys" finds "key" (EYKO-177). Matching is by
     * prefix, so the stem only has to be the start of the word that was said or written.
     */
    fun stem(word: String): String = when {
        word.length >= 6 && word.endsWith("ing") -> word.dropLast(3)
        word.length >= 5 && word.endsWith("ed") -> word.dropLast(2)
        word.length >= 5 && word.endsWith("es") -> word.dropLast(2)
        word.length >= 4 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }

    fun stems(words: List<String>): List<String> = words.map(::stem).distinct()

    /** The words of [text], lower case, in order. */
    fun tokens(text: String): List<String> = text.lowercase().split(Regex("[^a-z0-9']+")).map { it.trim('\'') }.filter { it.isNotEmpty() }

    /** Which of [stems] appear in [text] as the start of a word. */
    fun matched(text: String?, stems: List<String>): Set<String> =
        if (text.isNullOrEmpty()) emptySet() else tokens(text).let { t -> stems.filter { s -> t.any { it.startsWith(s) } }.toSet() }

    /** The index, among the space-separated words of [text], of the first word that starts with one of [stems]; -1 if none. */
    fun firstMatchIndex(text: String, stems: List<String>): Int =
        text.split(" ").indexOfFirst { w -> tokens(w).any { t -> stems.any { t.startsWith(it) } } }

    /** A keyword query for an fts4 table: any content word's stem, as a prefix ("key*" finds "keys", "los*" finds "lose"). */
    fun ftsQuery(words: List<String>): String? = stems(words).takeIf { it.isNotEmpty() }?.joinToString(" OR ") { "$it*" }

    /** Keyword hits ranked by how many different content words they contain (stable: ties keep their order). */
    fun <T> byWordsMatched(hits: List<T>, words: List<String>, text: (T) -> String): List<T> =
        stems(words).let { st -> hits.sortedByDescending { h -> matched(text(h), st).size } }

    fun videoKey(videoId: String, atS: Double) = "video:$videoId:${floor(atS / SLOT_S).toInt()}"

    /** [lists] are ranked lists, one per channel. A proof merges every hit with its key, keeping the first frame and quote. */
    fun fuse(lists: Map<String, List<Proof>>): List<Proof> {
        val score = LinkedHashMap<String, Double>()
        val merged = LinkedHashMap<String, Proof>()
        for ((_, list) in lists) list.forEachIndexed { rank, p ->
            score[p.key] = (score[p.key] ?: 0.0) + 1.0 / (RRF_K + rank + 1)
            merged[p.key] = merged[p.key]?.let { m ->
                m.copy(framePath = m.framePath ?: p.framePath, quote = m.quote ?: p.quote, text = m.text ?: p.text, atS = m.atS ?: p.atS,
                    startS = m.startS ?: p.startS, endS = m.endS ?: p.endS, matched = m.matched + p.matched)
            } ?: p
        }
        return merged.values.sortedWith(compareByDescending<Proof> { it.matched.size }.thenByDescending { score.getValue(it.key) })
    }

    /**
     * How many of a question's [contentWords] a proof must contain: half, rounded up, once there are two or more. One
     * shared word is not enough (Infinix, 7 Dec: with the meeting deleted, "selling price of the remote" answered with a
     * desk caption that only said "remote"). A one-word question keeps any deciding hit, so a frame found by its picture
     * alone still answers "where are my keys".
     */
    fun wordsNeeded(contentWords: Int): Int = if (contentWords < 2) 0 else (contentWords + 1) / 2

    /** "where are my glasses", "where's the remote": the person wants where the thing was left, not when it was picked up. */
    fun isWhere(question: String): Boolean = Regex("\\bwhere('s)?\\b").containsMatchIn(question.lowercase())

    /**
     * For a "where" question, the last moment of the top proof's video whose caption names the same words goes first:
     * that is where the thing was left. The video stays the one ranking chose (newer clips can show someone else's).
     * Infinix, 7 Dec: "where are my glasses" showed C2 at 17 s, glasses in a hand; at 68 s they lie on the table.
     */
    fun lastSeenFirst(ranked: List<Proof>): List<Proof> {
        val top = ranked.firstOrNull()?.takeIf { it.kind == Kind.VIDEO } ?: return ranked
        val last = ranked.filter { it.videoId == top.videoId && it.text != null && it.atS != null && it.matched.containsAll(top.matched) }
            .maxByOrNull { it.atS!! } ?: return ranked
        return listOf(last) + ranked.filter { it !== last }
    }

    fun answer(lists: Map<String, List<Proof>>, deciding: Set<String>, contentWords: Int = 0, where: Boolean = false): Answer {
        val need = wordsNeeded(contentWords)
        val keys = deciding.flatMap { lists[it].orEmpty() }.map { it.key }.toSet()
        // Meaning-only hits join a proof that a deciding channel found; they never add a proof of their own.
        val ranked = fuse(lists).filter { it.key in keys && it.matched.size >= need }
        val proofs = (if (where) lastSeenFirst(ranked) else ranked).take(TOP)
        if (proofs.isEmpty()) return Answer(false, NOT_FOUND, emptyList())
        return Answer(true, template(proofs.first()), proofs)
    }

    /** "In your video of 7 Oct 18:42, at 48 s: a person at a table with keys. Said: “…”." / "Your note of 9 Sep 21:30: “…”." */
    fun template(top: Proof): String = when (top.kind) {
        Kind.NOTE -> "Your note of ${top.whenText}: “${top.text.orEmpty().trim()}”"
        Kind.VIDEO -> buildString {
            append("In your video of ${top.whenText}")
            top.atS?.let { append(", at ${seconds(it)}") }
            top.text?.takeIf { it.isNotBlank() }?.let { append(": ${it.trim()}") }
            top.quote?.takeIf { it.isNotBlank() }?.let { append(". Said: “${it.trim()}”") }
        }
    }

    fun seconds(s: Double): String = if (s < 60) "${s.toInt()} s" else "${(s / 60).toInt()} min ${(s % 60).toInt()} s"

    private val WHEN = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH)

    /** A stored time (UTC "…Z"; very old notes have no zone and are read as local), plus [plusS] seconds, as "7 Oct 18:42" in [zone]. */
    fun whenText(stored: String, plusS: Double = 0.0, zone: ZoneId = ZoneId.systemDefault()): String = runCatching {
        val t = if (stored.endsWith("Z") || stored.contains('+')) Instant.parse(stored).atZone(zone) else LocalDateTime.parse(stored).atZone(zone)
        WHEN.format(t.plusSeconds(plusS.toLong()))
    }.getOrDefault(stored)

    /** The part of [text] around the first content word, about [width] characters, for a quote. */
    fun snippet(text: String, words: List<String>, width: Int = 160): String {
        val lower = text.lowercase()
        val at = stems(words).map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
        val from = (at - width / 3).coerceAtLeast(0).let { s -> if (s == 0) 0 else text.indexOf(' ', s).let { if (it < 0 || it > at) s else it + 1 } }
        val to = (from + width).coerceAtMost(text.length).let { e -> if (e == text.length) e else text.lastIndexOf(' ', e).let { if (it <= at) e else it } }
        return (if (from > 0) "…" else "") + text.substring(from, to).trim() + (if (to < text.length) "…" else "")
    }
}
