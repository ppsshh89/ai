package com.ppsshh89.fourai

import android.app.Application
import android.webkit.CookieManager

/**
 * 앱 전역 초기화 클래스
 * WebView 쿠키 매니저를 활성화해 구글 로그인 세션을 앱 재시작 후에도 유지한다.
 */
class FourAiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
        }
    }
}
