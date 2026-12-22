package com.ppsshh89.fourai.web

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent

/**
 * Android Custom Tabs 인앱 팝업 실행기.
 * 외부 브라우저로 완전히 튕기지 않고 앱 화면 바로 위에 인앱 탭을 띄우며,
 * 사용자가 [✕]를 누르면 즉시 단톡방 화면으로 복귀한다.
 * 삼성 인터넷(com.sec.android.app.sbrowser)이 Custom Tabs를 지원하면 우선 사용한다.
 */
object CustomTabHelper {

    private const val SAMSUNG_INTERNET_PACKAGE = "com.sec.android.app.sbrowser"
    private const val TOOLBAR_DARK_COLOR = 0xFF12161D.toInt()

    /**
     * 지정 URL을 Custom Tabs 인앱 팝업으로 연다.
     * 지원 브라우저가 없으면 기본 ACTION_VIEW 인텐트로 안전 폴백한다.
     *
     * @return 실행 성공 여부
     */
    fun openInAppTab(context: Context, url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false

        val colorParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(TOOLBAR_DARK_COLOR)
            .setSecondaryToolbarColor(TOOLBAR_DARK_COLOR)
            .setNavigationBarColor(TOOLBAR_DARK_COLOR)
            .build()

        val customTabsIntent = CustomTabsIntent.Builder()
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
            .setDefaultColorSchemeParams(colorParams)
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .setUrlBarHidingEnabled(false)
            .build()

        // 삼성 인터넷 Custom Tabs 우선 지정 → 미지원 시 시스템 기본 Custom Tabs 브라우저 선택
        val preferredPackage = resolvePreferredCustomTabsPackage(context)
        if (!preferredPackage.isNullOrBlank()) {
            customTabsIntent.intent.setPackage(preferredPackage)
        }

        val launchedCustomTab = runCatching {
            customTabsIntent.launchUrl(context, uri)
            true
        }.getOrDefault(false)

        if (launchedCustomTab) return true

        // 최후 안전 폴백: 기본 브라우저로 열기
        return runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }

    private fun resolvePreferredCustomTabsPackage(context: Context): String? {
        return runCatching {
            val candidates = listOf(SAMSUNG_INTERNET_PACKAGE)
            CustomTabsClient.getPackageName(context, candidates, true)
                ?: CustomTabsClient.getPackageName(context, emptyList(), false)
        }.getOrNull()
    }
}
