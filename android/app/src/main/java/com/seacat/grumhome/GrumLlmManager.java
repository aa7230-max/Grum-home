package com.seacat.grumhome;

import android.content.Context;
import android.util.Log;

/**
 * Grum Home LLM Manager
 * TSK-0003: Llm 및 아키텍처 개발 기능 도입의 기초가 되는 브릿지 클래스.
 */
public class GrumLlmManager {
    private static final String TAG = "GrumLlmManager";
    private final Context context;

    public GrumLlmManager(Context context) {
        this.context = context;
    }

    public void initializeLlmEngine() {
        Log.i(TAG, "Initializing local/remote LLM architecture for Grum Home...");
    }

    public String queryQuickPrompt(String prompt) {
        Log.d(TAG, "Query prompt received: " + prompt);
        // 향후 온디바이스 혹은 경량 API 연동 영역
        return "[Grum Home LLM Stub] 의도 파악 및 런처 가이드 응답입니다.";
    }
}
