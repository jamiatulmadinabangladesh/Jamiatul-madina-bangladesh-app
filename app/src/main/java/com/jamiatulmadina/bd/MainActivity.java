package com.jamiatulmadina.bd;

import android.annotation.SuppressLint;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import java.io.OutputStream;

public class MainActivity extends AppCompatActivity {

    private static final String HOME_URL =
            "https://jamiatulmadinabangladesh.github.io/Jamiatul-madina-bangladesh/";

    private WebView webView;
    private ProgressBar progressBar;
    private SwipeRefreshLayout swipeRefresh;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        swipeRefresh = findViewById(R.id.swipeRefresh);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportMultipleWindows(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        CookieManager.getInstance().setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }

        webView.addJavascriptInterface(new DownloadBridge(), "AndroidDownloader");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String url = uri.toString();
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    if (url.contains("jamiatulmadinabangladesh.github.io") || url.contains("github.com")) {
                        return false;
                    }
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    return true;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                swipeRefresh.setRefreshing(false);
                injectDownloadHook();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                } else {
                    progressBar.setVisibility(View.GONE);
                }
            }
        });

        webView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (url.startsWith("data:")) {
                saveDataUrl(url, mimetype);
                return;
            }
            if (url.startsWith("blob:")) {
                injectBlobDownloader(url);
                return;
            }
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                String fileName = URLUtil.guessFileName(url, contentDisposition, mimetype);
                request.setMimeType(mimetype);
                request.addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url));
                request.setTitle(fileName);
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);

                DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                if (dm != null) {
                    dm.enqueue(request);
                    Toast.makeText(this, "ডাউনলোড শুরু হয়েছে: " + fileName, Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                triggerPrintPdf();
            }
        });

        swipeRefresh.setOnRefreshListener(() -> webView.reload());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack();
                } else {
                    finish();
                }
            }
        });

        webView.loadUrl(HOME_URL);
    }

    private void injectDownloadHook() {
        String js = "(function(){"
                + "if(window.__jtmHooked) return; window.__jtmHooked = true;"
                + "window.print = function(){ AndroidDownloader.printCurrentPage(); };"
                + "const origClick = HTMLAnchorElement.prototype.click;"
                + "HTMLAnchorElement.prototype.click = function(){"
                + "  if(this.href && this.href.startsWith('blob:')){"
                + "    const r = new XMLHttpRequest(); r.open('GET', this.href, true); r.responseType = 'blob';"
                + "    const name = this.download || 'marksheet.png';"
                + "    r.onload = function(){ const fr = new FileReader(); fr.onloadend = function(){ AndroidDownloader.saveBase64(fr.result, name); }; fr.readAsDataURL(r.response); };"
                + "    r.send(); return;"
                + "  }"
                + "  return origClick.apply(this, arguments);"
                + "};"
                + "})();";
        webView.evaluateJavascript(js, null);
    }

    private void injectBlobDownloader(String blobUrl) {
        String js = "(function(){"
                + "fetch('" + blobUrl + "').then(r => r.blob()).then(b => {"
                + "  const fr = new FileReader();"
                + "  fr.onloadend = () => AndroidDownloader.saveBase64(fr.result, 'marksheet_download');"
                + "  fr.readAsDataURL(b);"
                + "});"
                + "})();";
        webView.evaluateJavascript(js, null);
    }

    private void saveDataUrl(String dataUrl, String fallbackMime) {
        try {
            String[] parts = dataUrl.split(",");
            if (parts.length < 2) return;
            String mime = fallbackMime != null ? fallbackMime : "image/png";
            if (parts[0].contains("image/png")) mime = "image/png";
            else if (parts[0].contains("application/pdf")) mime = "application/pdf";

            byte[] bytes = Base64.decode(parts[1], Base64.DEFAULT);
            String ext = mime.contains("pdf") ? ".pdf" : ".png";
            String fileName = "Marksheet_" + System.currentTimeMillis() + ext;
            writeBytesToDownloads(bytes, mime, fileName);
        } catch (Exception e) {
            Toast.makeText(this, "ফাইল সেভ করা যায়নি", Toast.LENGTH_SHORT).show();
        }
    }

    private void writeBytesToDownloads(byte[] data, String mime, String fileName) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                        os.write(data);
                    }
                    Toast.makeText(this, "সেভ হয়েছে: " + fileName, Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "সেভ করতে সমস্যা হয়েছে", Toast.LENGTH_SHORT).show();
        }
    }

    private void triggerPrintPdf() {
        PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (printManager != null) {
            PrintDocumentAdapter adapter = webView.createPrintDocumentAdapter("JamiatulMadina_Marksheet");
            printManager.print("Marksheet PDF", adapter, new PrintAttributes.Builder().build());
        }
    }

    public class DownloadBridge {
        @JavascriptInterface
        public void saveBase64(String dataUrl, String suggestedName) {
            runOnUiThread(() -> saveDataUrl(dataUrl, suggestedName != null && suggestedName.endsWith(".pdf") ? "application/pdf" : "image/png"));
        }

        @JavascriptInterface
        public void printCurrentPage() {
            runOnUiThread(() -> triggerPrintPdf());
        }
    }
}
