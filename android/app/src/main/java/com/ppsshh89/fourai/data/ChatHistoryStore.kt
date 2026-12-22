package com.ppsshh89.fourai.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 앱 내부 전용 다중 대화 세션 저장소.
 * 외부 Documents/JSON 백업 기능을 제거하고, 앱 내부 파일 + SharedPreferences로
 * 제미나이 스타일의 '최근 대화 목록'을 자동 유지한다.
 */
class ChatHistoryStore(private val context: Context) {

    companion object {
        private const val SESSIONS_FILE_NAME = "chat_sessions.json"
        private const val LEGACY_INTERNAL_FILE_NAME = "chat_history.json"
        private const val PREFS_NAME = "four_ai_chat_prefs"
        private const val KEY_LAST_SESSION_ID = "last_session_id"
    }

    private val sessionsFile: File
        get() = File(context.filesDir, SESSIONS_FILE_NAME)

    private val legacyFile: File
        get() = File(context.filesDir, LEGACY_INTERNAL_FILE_NAME)

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /** 마지막으로 열었던 대화방 ID를 읽는다. */
    fun getLastSessionId(): String? = prefs.getString(KEY_LAST_SESSION_ID, null)

    /** 마지막으로 연 대화방 ID를 저장한다. (새 채팅 상태면 null 저장) */
    fun setLastSessionId(sessionId: String?) {
        prefs.edit().apply {
            if (sessionId == null) remove(KEY_LAST_SESSION_ID)
            else putString(KEY_LAST_SESSION_ID, sessionId)
        }.apply()
    }

    /**
     * 저장된 대화방 목록을 최신순(updatedAt 내림차순)으로 불러온다.
     * 기존 단일 파일(chat_history.json) 기록이 있으면 1개 대화방으로 자동 이관한다.
     */
    fun loadSessions(): List<ChatSession> {
        val loaded = runCatching {
            if (!sessionsFile.exists()) return@runCatching null
            decodeSessions(sessionsFile.readText(Charsets.UTF_8))
        }.getOrNull()

        if (loaded != null) {
            return loaded.sortedByDescending { it.updatedAt }
        }

        // 이전 버전 단일 대화 파일이 남아 있으면 데이터 보존을 위해 1회 이관
        val migrated = migrateLegacyRounds()
        if (migrated.isNotEmpty()) {
            saveSessions(migrated)
        }
        return migrated
    }

    /**
     * 대화방 목록 전체를 앱 내부 저장소에 저장한다.
     */
    fun saveSessions(sessions: List<ChatSession>) {
        runCatching {
            val json = encodeSessions(sessions)
            val tmp = File(context.filesDir, "$SESSIONS_FILE_NAME.tmp")
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(sessionsFile)) {
                sessionsFile.writeText(json, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun migrateLegacyRounds(): List<ChatSession> {
        return runCatching {
            if (!legacyFile.exists()) return emptyList()
            val root = JSONObject(legacyFile.readText(Charsets.UTF_8))
            val rounds = decodeRoundsArray(root.optJSONArray("rounds"))
            if (rounds.isEmpty()) return emptyList()
            val now = System.currentTimeMillis()
            listOf(
                ChatSession(
                    id = "s_migrated_$now",
                    title = buildSessionTitle(rounds.first().question),
                    createdAt = now,
                    updatedAt = now,
                    rounds = rounds
                )
            )
        }.getOrDefault(emptyList())
    }

    private fun encodeSessions(sessions: List<ChatSession>): String {
        val root = JSONObject()
        root.put("version", 2)
        val arr = JSONArray()
        sessions.forEach { session ->
            val sObj = JSONObject()
            sObj.put("id", session.id)
            sObj.put("title", session.title)
            sObj.put("createdAt", session.createdAt)
            sObj.put("updatedAt", session.updatedAt)
            sObj.put("rounds", encodeRoundsArray(session.rounds))
            arr.put(sObj)
        }
        root.put("sessions", arr)
        return root.toString()
    }

    private fun decodeSessions(json: String): List<ChatSession> {
        val root = JSONObject(json)
        val arr = root.optJSONArray("sessions") ?: return emptyList()
        val result = mutableListOf<ChatSession>()
        for (i in 0 until arr.length()) {
            val sObj = arr.optJSONObject(i) ?: continue
            val id = sObj.optString("id", "").trim()
            if (id.isEmpty()) continue
            val rounds = decodeRoundsArray(sObj.optJSONArray("rounds"))
            val rawTitle = sObj.optString("title", "").trim()
            val title = rawTitle.ifBlank {
                rounds.firstOrNull()?.question?.let { buildSessionTitle(it) } ?: "새 대화"
            }
            val createdAt = sObj.optLong("createdAt", System.currentTimeMillis())
            val updatedAt = sObj.optLong("updatedAt", createdAt)
            result.add(
                ChatSession(
                    id = id,
                    title = title,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    rounds = rounds
                )
            )
        }
        return result
    }

    private fun encodeRoundsArray(rounds: List<MeetingRound>): JSONArray {
        val roundsArr = JSONArray()
        rounds.forEach { round ->
            val rObj = JSONObject()
            rObj.put("id", round.id)
            rObj.put("question", round.question)
            rObj.put("createdAt", round.createdAt)

            val resObj = JSONObject()
            AiElement.ALL_ORDERED.forEach { element ->
                val res = round.responses[element] ?: AgentResponse()
                val eObj = JSONObject()
                eObj.put("text", res.text)
                eObj.put("status", res.status.name)
                eObj.put("sourceUrl", res.sourceUrl)
                eObj.put("savedAt", res.savedAt)
                eObj.put("errorHint", res.errorHint)
                eObj.put("modelUsed", res.modelUsed)

                val srcArr = JSONArray()
                res.sources.forEach { src ->
                    srcArr.put(
                        JSONObject().apply {
                            put("title", src.title)
                            put("url", src.url)
                        }
                    )
                }
                eObj.put("sources", srcArr)
                resObj.put(element.key, eObj)
            }
            rObj.put("responses", resObj)
            roundsArr.put(rObj)
        }
        return roundsArr
    }

    private fun decodeRoundsArray(arr: JSONArray?): List<MeetingRound> {
        if (arr == null) return emptyList()
        val result = mutableListOf<MeetingRound>()
        for (i in 0 until arr.length()) {
            val rObj = arr.optJSONObject(i) ?: continue
            val id = rObj.optString("id", "r_${System.currentTimeMillis()}_$i")
            val question = rObj.optString("question", "").trim()
            if (question.isEmpty()) continue
            val createdAt = rObj.optString("createdAt", formatKoreanTimeNow())

            val resObj = rObj.optJSONObject("responses")
            val map = mutableMapOf<AiElement, AgentResponse>()
            AiElement.ALL_ORDERED.forEach { element ->
                val rawField = resObj?.opt(element.key)
                val parsed = when (rawField) {
                    is JSONObject -> {
                        val text = rawField.optString("text", "")
                        val statusStr = rawField.optString("status", "")
                        val status = runCatching { ResponseStatus.valueOf(statusStr) }
                            .getOrElse {
                                if (text.isNotBlank()) ResponseStatus.COMPLETED else ResponseStatus.PENDING
                            }
                        val sources = mutableListOf<SourceLink>()
                        val srcArr = rawField.optJSONArray("sources")
                        if (srcArr != null) {
                            for (j in 0 until srcArr.length()) {
                                val sObj = srcArr.optJSONObject(j) ?: continue
                                val url = sObj.optString("url", "")
                                if (url.startsWith("http")) {
                                    sources.add(
                                        SourceLink(
                                            title = sObj.optString("title", url),
                                            url = url
                                        )
                                    )
                                }
                            }
                        }
                        AgentResponse(
                            text = text,
                            status = status,
                            sourceUrl = rawField.optString("sourceUrl", ""),
                            savedAt = rawField.optString("savedAt", ""),
                            errorHint = rawField.optString("errorHint", ""),
                            sources = sources,
                            modelUsed = rawField.optString("modelUsed", "")
                        )
                    }
                    is String -> AgentResponse(
                        text = rawField,
                        status = if (rawField.isNotBlank()) ResponseStatus.COMPLETED else ResponseStatus.PENDING
                    )
                    else -> AgentResponse()
                }
                map[element] = parsed
            }
            result.add(
                MeetingRound(
                    id = id,
                    question = question,
                    createdAt = createdAt,
                    responses = map
                )
            )
        }
        return result
    }
}
