package com.seacat.grumhome;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** 펫 말풍선의 메모가 서버와 주고받는 통신만 맡아요 (화면은 OverlayService가 그려요). */
final class PetNotes {
    private PetNotes() {}

    static final class Res {
        final int code;
        final String body;
        Res(int code, String body) { this.code = code; this.body = body; }
    }

    /** 서버 호출. 실패(연결 안 됨)는 예외로 올려요. 4xx/5xx는 code로 구분해요. */
    static Res call(String base, String token, String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base.replaceAll("/+$", "") + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = body.toString().getBytes("UTF-8");
            try (OutputStream o = c.getOutputStream()) { o.write(bytes); }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while (in != null && (n = in.read(buf)) > 0) bo.write(buf, 0, n);
        c.disconnect();
        return new Res(code, bo.toString("UTF-8"));
    }
}
