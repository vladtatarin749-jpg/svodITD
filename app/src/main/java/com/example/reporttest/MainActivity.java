package com.example.reporttest;

import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class MainActivity extends AppCompatActivity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);

        webView.addJavascriptInterface(new NativeBridge(), "AndroidBridge");
        webView.setWebViewClient(new WebViewClient());
        setContentView(webView);

        webView.loadUrl("file:///android_asset/index.html");
    }

    public class NativeBridge {
        @JavascriptInterface
        public void fetchReport(String targetUrl, String user, String pass) {
            new Thread(() -> {
                HttpURLConnection conn = null;
                try {
                    URL url = new URL(targetUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(60000); // 60 секунд вместо 20


                    String token = Base64.encodeToString(
                            (user + ":" + pass).getBytes(StandardCharsets.UTF_8),
                            Base64.NO_WRAP
                    );
                    conn.setRequestProperty("Authorization", "Basic " + token);
                    conn.setRequestProperty("Accept", "application/json");

                    int code = conn.getResponseCode();
                    String msg = conn.getResponseMessage();
                    InputStream stream = (code >= 200 && code < 400)
                            ? conn.getInputStream()
                            : conn.getErrorStream();

                    StringBuilder sb = new StringBuilder();
                    if (stream != null) {
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                sb.append(line).append('\n');
                                if (sb.length() > 2500) break;
                            }
                        }
                    }

                    final String statusText = "HTTP " + code + (msg != null ? " " + msg : "");
                    final String bodyText = sb.toString();
                    final boolean isOk = (code >= 200 && code < 300);

                    runOnUiThread(() -> webView.evaluateJavascript(
                            "onNativeResult(" + isOk + ", " + jsonQuote(statusText) + ", " + jsonQuote(bodyText) + ");",
                            null
                    ));
                } catch (Exception e) {
                    final String errText = e.getClass().getSimpleName() + ": " + e.getMessage();
                    runOnUiThread(() -> webView.evaluateJavascript(
                            "onNativeResult(false, 'Ошибка нативного запроса', " + jsonQuote(errText) + ");",
                            null
                    ));
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }).start();
        }

        private String jsonQuote(String s) {
            if (s == null) return "\"\"";
            String escaped = s
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r");
            return "\"" + escaped + "\"";
        }
    }
}
