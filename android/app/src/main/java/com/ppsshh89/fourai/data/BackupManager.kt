package com.ppsshh89.fourai.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 로컬 저장소 및 Documents/AI단톡방_자동백업.json 단일 파일 자동 백업/복원 매니저
 * 웹 런처(index.html)의 백업 JSON 형식과 완벽히 호환된다.
 */
class BackupManager(private val context: Context) {

    companion object {
        const val BACKUP_FILE_NAME = "AI단톡방_자동백업.json"
        private const val INTERNAL_FILE_NAME = "chat_history.json"
        private const val PREF_BACKUP_URI = "four_ai_backup_prefs"
        private const val KEY_MEDIA_URI = "last_backup_media_uri"
    }

    private val internalFile: File
        get() = File(context.filesDir, INTERNAL_FILE_NAME)

    private val prefs by lazy {
        context.getSharedPreferences(PREF_BACKUP_URI, Context.MODE_PRIVATE)
    }

    /**
     * 백업 결과 요약
     */
    data class BackupResult(
        val success: Boolean,
        val message: String,
        val roundCount: Int = 0
    )

    /**
     * 복원 결과 요약
     */
    data class RestoreResult(
        val success: Boolean,
        val rounds: List<MeetingRound> = emptyList(),
        val message: String,
        val needsFilePicker: Boolean = false
    )

    /**
     * 앱 내부 저장소에서 대화 기록을 즉시 불러온다.
     */
    fun loadInternal(): List<MeetingRound> {
        return runCatching {
            if (!internalFile.exists()) return emptyList()
            val text = internalFile.readText(Charsets.UTF_8)
            decodeRounds(text)
        }.getOrDefault(emptyList())
    }

    /**
     * 앱 내부 저장소에 대화 기록을 저장한다.
     */
    fun saveInternal(rounds: List<MeetingRound>) {
        runCatching {
            internalFile.writeText(encodeRounds(rounds), Charsets.UTF_8)
        }
    }

    /**
     * 내부 저장소 + Documents/AI단톡방_자동백업.json 단일 파일에 덮어쓰기 자동 백업한다.
     */
    fun saveAutoBackup(rounds: List<MeetingRound>): BackupResult {
        val json = encodeRounds(rounds)
        saveInternal(rounds)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(json, rounds.size)
        } else {
            saveViaLegacyDocuments(json, rounds.size)
        }
    }

    /**
     * Documents/AI단톡방_자동백업.json 파일에서 대화를 복원한다.
     * 재설치 후 MediaStore 소유권이 없는 경우 needsFilePicker = true를 반환해 SAF 선택기로 자연스럽게 유도한다.
     */
    fun restoreFromDocuments(): RestoreResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val foundUri = findExistingMediaStoreUri()
            if (foundUri != null) {
                val readAttempt = runCatching {
                    context.contentResolver.openInputStream(foundUri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    }
                }.getOrNull()

                if (!readAttempt.isNullOrBlank()) {
                    val rounds = runCatching { decodeRounds(readAttempt) }.getOrNull()
                    if (rounds != null) {
                        saveInternal(rounds)
                        return RestoreResult(
                            success = true,
                            rounds = rounds,
                            message = "Documents/$BACKUP_FILE_NAME 파일에서 ${rounds.size}건을 복원했습니다."
                        )
                    }
                }
                return RestoreResult(
                    success = false,
                    message = "재설치 등으로 자동 읽기 권한이 없어 파일 선택기를 엽니다. Documents/$BACKUP_FILE_NAME 파일을 선택해 주세요.",
                    needsFilePicker = true
                )
            }
            return RestoreResult(
                success = false,
                message = "Documents 폴더에서 백업 파일을 직접 찾지 못했습니다. 파일 선택기에서 백업 JSON을 골라 주세요.",
                needsFilePicker = true
            )
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val file = File(dir, BACKUP_FILE_NAME)
            if (!file.exists()) {
                return RestoreResult(
                    success = false,
                    message = "Documents/$BACKUP_FILE_NAME 파일이 없습니다. 파일 선택기로 찾아 복원해 보세요.",
                    needsFilePicker = true
                )
            }
            return runCatching {
                val rounds = decodeRounds(file.readText(Charsets.UTF_8))
                saveInternal(rounds)
                RestoreResult(
                    success = true,
                    rounds = rounds,
                    message = "Documents/$BACKUP_FILE_NAME 파일에서 ${rounds.size}건을 복원했습니다."
                )
            }.getOrElse {
                RestoreResult(
                    success = false,
                    message = "백업 파일을 읽는 중 오류가 발생했습니다: ${it.localizedMessage}",
                    needsFilePicker = true
                )
            }
        }
    }

    /**
     * 사용자가 SAF 파일 선택기로 선택한 URI에서 백업 JSON 복원
     */
    fun restoreFromUri(uri: Uri): RestoreResult {
        return runCatching {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
            if (content.isBlank()) {
                return RestoreResult(false, message = "선택한 파일이 비어 있습니다.")
            }
            val rounds = decodeRounds(content)
            saveInternal(rounds)
            RestoreResult(
                success = true,
                rounds = rounds,
                message = "선택한 백업 파일에서 대화 ${rounds.size}건을 복원했습니다."
            )
        }.getOrElse {
            RestoreResult(false, message = "백업 JSON 형식이 올바르지 않거나 읽을 수 없습니다.")
        }
    }

    private fun saveViaMediaStore(json: String, count: Int): BackupResult {
        val resolver = context.contentResolver
        val existingUri = findExistingMediaStoreUri()
        val targetUri: Uri? = if (existingUri != null) {
            // 기존 단일 파일에 그대로 덮어쓰기 시도
            val overwritten = runCatching {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                true
            }.getOrDefault(false)
            if (overwritten) {
                return BackupResult(
                    success = true,
                    message = "Documents/$BACKUP_FILE_NAME 자동 백업 완료 (${count}건)",
                    roundCount = count
                )
            }
            null
        } else null

        val createdUri = targetUri ?: runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, BACKUP_FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Files.getContentUri("external")
            val uri = resolver.insert(collection, values) ?: return@runCatching null
            resolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val finish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, finish, null, null)
            prefs.edit().putString(KEY_MEDIA_URI, uri.toString()).apply()
            uri
        }.getOrNull()

        return if (createdUri != null) {
            BackupResult(
                success = true,
                message = "Documents/$BACKUP_FILE_NAME 저장 완료 (${count}건)",
                roundCount = count
            )
        } else {
            BackupResult(
                success = false,
                message = "내부 저장은 완료했으나 Documents 백업에 실패했습니다."
            )
        }
    }

    private fun findExistingMediaStoreUri(): Uri? {
        val savedUriStr = prefs.getString(KEY_MEDIA_URI, null)
        if (!savedUriStr.isNullOrBlank()) {
            val uri = Uri.parse(savedUriStr)
            val exists = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns._ID),
                    null,
                    null,
                    null
                )?.use { it.moveToFirst() } ?: false
            }.getOrDefault(false)
            if (exists) return uri
        }

        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(BACKUP_FILE_NAME)

        return runCatching {
            context.contentResolver.query(collection, projection, selection, selectionArgs, null)
                ?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val rel = cursor.getString(2).orEmpty()
                        if (rel.contains(Environment.DIRECTORY_DOCUMENTS)) {
                            val id = cursor.getLong(0)
                            return@use ContentUris.withAppendedId(collection, id)
                        }
                    }
                    null
                }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun saveViaLegacyDocuments(json: String, count: Int): BackupResult {
        return runCatching {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, BACKUP_FILE_NAME)
            file.writeText(json, Charsets.UTF_8)
            BackupResult(
                success = true,
                message = "Documents/$BACKUP_FILE_NAME 저장 완료 (${count}건)",
                roundCount = count
            )
        }.getOrElse {
            BackupResult(
                success = false,
                message = "내부 저장은 완료했으나 Documents 백업에 실패했습니다: ${it.localizedMessage}"
            )
        }
    }

    /**
     * 대화 목록을 JSON 문자열로 직렬화 (index.html과 동일 스키마)
     */
    private fun encodeRounds(rounds: List<MeetingRound>): String {
        val root = JSONObject()
        root.put("app", "4원소 AI 단톡방")
        root.put("version", 1)
        root.put(
            "exportedAt",
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.KOREAN).format(Date())
        )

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

        root.put("rounds", roundsArr)
        return root.toString(2)
    }

    /**
     * JSON 문자열을 대화 목록으로 역직렬화 (웹 런처의 단순 형식과 앱 확장 형식 모두 지원)
     */
    private fun decodeRounds(json: String): List<MeetingRound> {
        val root = JSONObject(json)
        val arr = root.optJSONArray("rounds") ?: return emptyList()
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
                            sources = sources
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
