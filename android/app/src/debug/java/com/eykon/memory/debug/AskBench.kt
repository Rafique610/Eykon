package com.eykon.memory.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.eykon.memory.MemoryApp
import com.eykon.memory.retrieval.AskService
import com.eykon.memory.video.VideoSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Debug builds only (EYKO-185). Reads `files/askbench/questions.tsv` (id, clip file name, question; tab separated) and,
 * for each line, writes one JSON line to `files/askbench/answers.jsonl`:
 *  - "a": the Ask screen's answer, from [AskService.ask] exactly as the screen calls it (measure A);
 *  - "b": the frame search over the question's own video only, no cut-off, top 5 windows (measure B).
 * It only reads the database. `files/askbench/done` is written last.
 *   adb shell am broadcast -n com.eykon.memory/.debug.AskBench -a com.eykon.memory.debug.ASK_BENCH
 */
class AskBench : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = MemoryApp.instance
        val dir = File(app.filesDir, "askbench")
        File(dir, "done").delete()
        scope.launch {
            val db = { app.database.openHelper.writableDatabase }
            val ask = AskService(app.database.memoryDao(), db)
            val videoOf = HashMap<String, String>()
            db().query("SELECT display_name, video_id FROM videos WHERE status = 'ready'").use { c ->
                while (c.moveToNext()) if (!c.isNull(0)) videoOf[c.getString(0)] = c.getString(1)
            }
            val lines = File(dir, "questions.tsv").readLines().filter { it.isNotBlank() }
            File(dir, "answers.jsonl").bufferedWriter().use { out ->
                lines.forEachIndexed { i, line ->
                    val (id, clip, question) = line.split('\t', limit = 3)
                    val row = JSONObject().put("id", id).put("clip", clip)
                    val video = videoOf[clip]
                    row.put("video_id", video ?: JSONObject.NULL)
                    try {
                        val a = ask.ask(question)
                        row.put("a", JSONObject().put("found", a.found).put("ms", a.ms).put("proofs", JSONArray(a.proofs.map { p ->
                            JSONObject().put("channel", p.channel).put("video_id", p.videoId ?: JSONObject.NULL).put("at_s", p.atS ?: JSONObject.NULL)
                                .put("start_s", p.startS ?: JSONObject.NULL).put("end_s", p.endS ?: JSONObject.NULL)
                        })))
                        if (video != null) {
                            row.put("b", JSONArray(VideoSearch.frames(db(), question, 5, onlyVideo = video).map { h ->
                                JSONObject().put("t_s", h.tS).put("start_s", h.startS).put("end_s", h.endS).put("score", h.score.toDouble())
                            }))
                        }
                    } catch (e: Exception) {
                        row.put("error", "${e.javaClass.simpleName}: ${e.message}")
                    }
                    out.write(row.toString()); out.newLine()
                    if (i % 25 == 0) Log.i(TAG, "${i + 1} of ${lines.size}")
                }
            }
            File(dir, "done").writeText("${lines.size}\n")
            Log.i(TAG, "done: ${lines.size} questions")
        }
    }

    companion object {
        private const val TAG = "EykonAskBench"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
