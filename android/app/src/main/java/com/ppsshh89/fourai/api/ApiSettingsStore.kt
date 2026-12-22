package com.ppsshh89.fourai.api

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 사용자가 설정(⚙️)에서 관리하는 Google AI Studio 무료 티어 API 및 모델 매핑 설정
 */
data class ApiSettings(
    val apiKey: String = "",
    val panelModel: String = DEFAULT_PANEL_MODEL,
    val panelFallbackModel: String = DEFAULT_PANEL_FALLBACK_MODEL,
    val chairmanModel: String = DEFAULT_CHAIRMAN_MODEL,
    val chairmanFallbackModel: String = DEFAULT_CHAIRMAN_FALLBACK_MODEL,
    val autoOpenCarbonTab: Boolean = true // 기본값 ON: 4단계 요약 직후 진짜 삼브 웹 카본 자동 팝업
) {
    val hasApiKey: Boolean
        get() = apiKey.trim().isNotEmpty()

    /** 비어 있는 모델명은 기본값으로 자동 보정해 반환한다. */
    fun normalized(): ApiSettings = copy(
        apiKey = apiKey.trim(),
        panelModel = panelModel.trim().ifBlank { DEFAULT_PANEL_MODEL },
        panelFallbackModel = panelFallbackModel.trim().ifBlank { DEFAULT_PANEL_FALLBACK_MODEL },
        chairmanModel = chairmanModel.trim().ifBlank { DEFAULT_CHAIRMAN_MODEL },
        chairmanFallbackModel = chairmanFallbackModel.trim().ifBlank { DEFAULT_CHAIRMAN_FALLBACK_MODEL }
    )

    companion object {
        // 1~3단계(Hydrogen, Helium, Neon) 기본 모델 및 실패 시 폴백
        const val DEFAULT_PANEL_MODEL = "gemini-helium"
        const val DEFAULT_PANEL_FALLBACK_MODEL = "gemini-2.5-flash"

        // 4단계(Carbon 팀장 대행) 기본 모델 및 실패 시 폴백 (고추론 프롬프트 자동 적용)
        const val DEFAULT_CHAIRMAN_MODEL = "gemini-2.5-pro"
        const val DEFAULT_CHAIRMAN_FALLBACK_MODEL = "gemini-helium"

        // 무료 API 키 발급 안내 페이지 (Custom Tabs 인앱 팝업으로 오픈)
        const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"
    }
}

/**
 * 기기 로컬 보안 저장소 (EncryptedSharedPreferences 우선 사용).
 * 특정 단말의 Keystore 오류 시에도 앱이 죽지 않도록 앱 전용 MODE_PRIVATE 저장소로 안전 폴백한다.
 */
class ApiSettingsStore(context: Context) {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences by lazy { createSecureOrFallbackPrefs(appContext) }

    val isEncryptedStorage: Boolean
        get() = encryptedReady

    private var encryptedReady: Boolean = false

    fun load(): ApiSettings {
        return ApiSettings(
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
            panelModel = prefs.getString(KEY_PANEL_MODEL, ApiSettings.DEFAULT_PANEL_MODEL)
                .orEmpty().ifBlank { ApiSettings.DEFAULT_PANEL_MODEL },
            panelFallbackModel = prefs.getString(
                KEY_PANEL_FALLBACK_MODEL,
                ApiSettings.DEFAULT_PANEL_FALLBACK_MODEL
            ).orEmpty().ifBlank { ApiSettings.DEFAULT_PANEL_FALLBACK_MODEL },
            chairmanModel = prefs.getString(
                KEY_CHAIRMAN_MODEL,
                ApiSettings.DEFAULT_CHAIRMAN_MODEL
            ).orEmpty().ifBlank { ApiSettings.DEFAULT_CHAIRMAN_MODEL },
            chairmanFallbackModel = prefs.getString(
                KEY_CHAIRMAN_FALLBACK_MODEL,
                ApiSettings.DEFAULT_CHAIRMAN_FALLBACK_MODEL
            ).orEmpty().ifBlank { ApiSettings.DEFAULT_CHAIRMAN_FALLBACK_MODEL },
            autoOpenCarbonTab = prefs.getBoolean(KEY_AUTO_OPEN_CARBON_TAB, true)
        )
    }

    fun save(settings: ApiSettings) {
        val clean = settings.normalized()
        prefs.edit()
            .putString(KEY_API_KEY, clean.apiKey)
            .putString(KEY_PANEL_MODEL, clean.panelModel)
            .putString(KEY_PANEL_FALLBACK_MODEL, clean.panelFallbackModel)
            .putString(KEY_CHAIRMAN_MODEL, clean.chairmanModel)
            .putString(KEY_CHAIRMAN_FALLBACK_MODEL, clean.chairmanFallbackModel)
            .putBoolean(KEY_AUTO_OPEN_CARBON_TAB, clean.autoOpenCarbonTab)
            .apply()
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_API_KEY).apply()
    }

    private fun createSecureOrFallbackPrefs(ctx: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val encrypted = EncryptedSharedPreferences.create(
                ctx,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            encryptedReady = true
            encrypted
        }.getOrElse {
            encryptedReady = false
            ctx.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val ENCRYPTED_PREFS_NAME = "four_ai_secure_api_prefs"
        private const val FALLBACK_PREFS_NAME = "four_ai_api_prefs"

        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_PANEL_MODEL = "panel_model"
        private const val KEY_PANEL_FALLBACK_MODEL = "panel_fallback_model"
        private const val KEY_CHAIRMAN_MODEL = "chairman_model"
        private const val KEY_CHAIRMAN_FALLBACK_MODEL = "chairman_fallback_model"
        private const val KEY_AUTO_OPEN_CARBON_TAB = "auto_open_carbon_tab"

        /** UI 표시용 마스킹 문자열 (예: AIza••••1234) */
        fun maskApiKey(raw: String): String {
            val k = raw.trim()
            if (k.isEmpty()) return "미등록"
            if (k.length <= 8) return "••••" + k.takeLast(2)
            return k.take(4) + "••••" + k.takeLast(4)
        }
    }
}
