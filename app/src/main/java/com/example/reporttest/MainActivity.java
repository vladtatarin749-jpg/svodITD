package com.example.reporttest;

import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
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
        settings.setAllowFileAccess(true);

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
                    conn.setReadTimeout(60000);

                    String token = Base64.encodeToString(
                            (user + ":" + pass).getBytes(StandardCharsets.UTF_8),
                            Base64.NO_WRAP
                    );
                    conn.setRequestProperty("Authorization", "Basic " + token);
                    conn.setRequestProperty("Accept", "application/json, */*");

                    int code = conn.getResponseCode();
                    String msg = conn.getResponseMessage();
                    InputStream stream = (code >= 200 && code < 400)
                            ? conn.getInputStream()
                            : conn.getErrorStream();

                    StringBuilder sb = new StringBuilder();
                    if (stream != null) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = stream.read(buf)) != -1) {
                            sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                            if (sb.length() > 250000) break;
                        }
                        stream.close();
                    }

                    final boolean isOk = (code >= 200 && code < 300);
                    final String statusText = "HTTP " + code + (msg != null ? " " + msg : "");
                    final String bodyText = sb.toString();

                    runOnUiThread(() -> webView.evaluateJavascript(
                            "onNativeResult(" + isOk + ", " + jsonQuote(statusText) + ", " + jsonQuote(bodyText) + ");",
                            null
                    ));
                } catch (Exception e) {
                    final String errText = e.getClass().getSimpleName() + ": " + e.getMessage() + " [" + targetUrl + "]";
                    runOnUiThread(() -> webView.evaluateJavascript(
                            "onNativeResult(false, 'Ошибка нативного запроса', " + jsonQuote(errText) + ");",
                            null
                    ));
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }).start();
        }

        @JavascriptInterface
        public void downloadReport(String targetUrl, String user, String pass) {
            new Thread(() -> {
                HttpURLConnection conn = null;
                try {
                    URL url = new URL(targetUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(90000);

                    String token = Base64.encodeToString(
                            (user + ":" + pass).getBytes(StandardCharsets.UTF_8),
                            Base64.NO_WRAP
                    );
                    conn.setRequestProperty("Authorization", "Basic " + token);
                    conn.setRequestProperty("Accept", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, application/octet-stream, */*");

                    int code = conn.getResponseCode();
                    String msg = conn.getResponseMessage();
                    final String statusText = "HTTP " + code + (msg != null ? " " + msg : "");

                    if (code < 200 || code >= 300) {
                        InputStream errStream = conn.getErrorStream();
                        StringBuilder errSb = new StringBuilder();
                        if (errStream != null) {
                            byte[] buf = new byte[4096];
                            int n;
                            while ((n = errStream.read(buf)) != -1) {
                                errSb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                                if (errSb.length() > 4000) break;
                            }
                            errStream.close();
                        }
                        final String errBody = errSb.toString();
                        runOnUiThread(() -> webView.evaluateJavascript(
                                "onExcelDownloaded(false, " + jsonQuote(statusText) + ", " + jsonQuote(errBody) + ");",
                                null
                        ));
                        return;
                    }

                    File outFile = new File(getFilesDir(), "etd_report.xlsx");
                    ByteArrayOutputStream memOut = new ByteArrayOutputStream();
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(outFile, false)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                            memOut.write(buf, 0, n);
                        }
                        fos.flush();
                    }

                    final String b64 = Base64.encodeToString(memOut.toByteArray(), Base64.NO_WRAP);
                    runOnUiThread(() -> webView.evaluateJavascript(
                            "onExcelDownloaded(true, " + jsonQuote(statusText + " (" + outFile.length() + " байт)") + ", " + jsonQuote(b64) + ");",
                            null
                    ));
                } catch (Exception e) {
                    final String errText = e.getClass().getSimpleName() + ": " + e.getMessage() + " [" + targetUrl + "]";
                    runOnUiThread(() -> webView.evaluateJavascript(
                            "onExcelDownloaded(false, 'Ошибка скачивания отчёта', " + jsonQuote(errText) + ");",
                            null
                    ));
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }).start();
        }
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
