# 구름 홈 — R8/ProGuard 규칙
#
# 지금은 build.gradle 의 release 블록에서 minifyEnabled false 라서 이 규칙은 쓰이지 않아요.
# 그래도 나중에 줄이기를 켜더라도 Capacitor 플러그인·MediaPipe·WebView 리플렉션이 잘리지 않게
# 미리 적어 둡니다. (v1.0.3 에서 이 규칙이 없어 플러그인 메서드가 전부 사라진 적이 있어요.)

# --- 이 앱 ---
-keep class com.seacat.grumhome.** { *; }
-keepclassmembers class com.seacat.grumhome.** { *; }

# --- Capacitor 플러그인: 이름으로 찾고(@CapacitorPlugin) 메서드도 이름으로 부릅니다(@PluginMethod) ---
-keep class com.getcapacitor.** { *; }
-keep @com.getcapacitor.annotation.CapacitorPlugin class * { *; }
-keepclassmembers class * {
    @com.getcapacitor.PluginMethod <methods>;
}
-keepclassmembers class * extends com.getcapacitor.Plugin {
    public *;
}
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# --- MediaPipe(손 인식) — JNI 가 클래스·필드를 이름으로 찾아요 ---
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**

# --- WebView 안에서 부르는 자바스크립트 다리 ---
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# 줄이기를 켜도 스택트레이스를 읽을 수 있게 (필요 없으면 지워도 돼요)
-keepattributes SourceFile,LineNumberTable
