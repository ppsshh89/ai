# ProGuard 규칙 (릴리즈 축소 비활성화 상태이나 향후 활성화를 위해 기본 규칙 보존)
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
