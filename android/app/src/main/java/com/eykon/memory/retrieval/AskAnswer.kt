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
)

/** The answer and the proofs behind it, best first. [found] is false when nothing passed its channel's cut-off. */
data class Answer(val found: Boolean, val text: String, val proofs: List<Proof>, val ms: Long = 0)

/**
 * The pure part of the one Ask screen (EYKO-151, with EYKO-23 fusion and EYKO-24 answer): no Android, no database.
 * Rules: an answer needs at least one hit from a deciding channel (a keyword hit in notes or video texts, or a frame
 * whose MobileCLIP score passes the measured cut-off of EYKO-138); meaning-only text hits help ranking but never decide
 * alone. Lists are fused with RRF (k = 60, Phase 1). The answer is a template from the top proof; no proof, no answer.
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
        "remember", "today", "yesterday",
    )

    /** The question's content words (lower case, 3+ letters, no question words): what a keyword hit must contain. */
    fun contentWords(question: String): List<String> =
        question.lowercase().split(Regex("[^a-z0-9']+")).map { it.trim('\'') }.filter { it.length > 2 && it !in STOP }.distinct()

    /** A keyword query for an fts4 table: any content word, each also as a prefix ("key" finds "keys"). */
    fun ftsQuery(words: List<String>): String? = words.takeIf { it.isNotEmpty() }?.joinToString(" OR ") { "$it*" }

    /** Keyword hits ranked by how many different content words they contain (stable: ties keep their order). */
    fun <T> byWordsMatched(hits: List<T>, words: List<String>, text: (T) -> String): List<T> =
        hits.sortedByDescending { h -> text(h).lowercase().let { t -> words.count { w -> Regex("\\b${Regex.escape(w)}").containsMatchIn(t) } } }

    fun videoKey(videoId: String, atS: Double) = "video:$videoId:${floor(atS / SLOT_S).toInt()}"

    /** [lists] are ranked lists, one per channel. A proof merges every hit with its key, keeping the first frame and quote. */
    fun fuse(lists: Map<String, List<Proof>>): List<Proof> {
        val score = LinkedHashMap<String, Double>()
        val merged = LinkedHashMap<String, Proof>()
        for ((_, list) in lists) list.forEachIndexed { rank, p ->
            score[p.key] = (score[p.key] ?: 0.0) + 1.0 / (RRF_K + rank + 1)
            merged[p.key] = merged[p.key]?.let { m ->
                m.copy(framePath = m.framePath ?: p.framePath, quote = m.quote ?: p.quote, text = m.text ?: p.text, atS = m.atS ?: p.atS)
            } ?: p
        }
        return score.entries.sortedByDescending { it.value }.map { merged.getValue(it.key) }
    }

    fun answer(lists: Map<String, List<Proof>>, deciding: Set<String>): Answer {
        if (deciding.none { lists[it].orEmpty().isNotEmpty() }) return Answer(false, NOT_FOUND, emptyList())
        val keys = deciding.flatMap { lists[it].orEmpty() }.map { it.key }.toSet()
        // Meaning-only hits join a proof that a deciding channel found; they never add a proof of their own.
        val proofs = fuse(lists).filter { it.key in keys }.take(TOP)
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

    /** A stored time (UTC "…Z" for videos, local for notes), plus [plusS] seconds, as "7 Oct 18:42" in [zone]. */
    fun whenText(stored: String, plusS: Double = 0.0, zone: ZoneId = ZoneId.systemDefault()): String = runCatching {
        val t = if (stored.endsWith("Z") || stored.contains('+')) Instant.parse(stored).atZone(zone) else LocalDateTime.parse(stored).atZone(zone)
        WHEN.format(t.plusSeconds(plusS.toLong()))
    }.getOrDefault(stored)

    /** The part of [text] around the first content word, about [width] characters, for a quote. */
    fun snippet(text: String, words: List<String>, width: Int = 160): String {
        val lower = text.lowercase()
        val at = words.map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
        val from = (at - width / 3).coerceAtLeast(0).let { s -> if (s == 0) 0 else text.indexOf(' ', s).let { if (it < 0 || it > at) s else it + 1 } }
        val to = (from + width).coerceAtMost(text.length).let { e -> if (e == text.length) e else text.lastIndexOf(' ', e).let { if (it <= at) e else it } }
        return (if (from > 0) "…" else "") + text.substring(from, to).trim() + (if (to < text.length) "…" else "")
    }
}
