package com.peps.bootlogostudio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private WebView wv;
    private ValueCallback<Uri[]> fileCb;
    private static final int SAVE_REQUEST = 2;
    private String saveCallback;
    private OutputStream saveStream;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        wv = new WebView(this);
        setContentView(wv);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        wv.addJavascriptInterface(new Bridge(), "Android");
        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    Intent intent = p.createIntent();
                    String[] accepts = p.getAcceptTypes();
                    if (accepts != null) {
                        for (String a : accepts) {
                            if (a != null && (a.contains(".img") || a.equals("application/octet-stream"))) {
                                intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                                intent.addCategory(Intent.CATEGORY_OPENABLE);
                                intent.setType("*/*");
                                break;
                            }
                        }
                    }
                    startActivityForResult(intent, 1);
                } catch (Exception e) {
                    fileCb = null;
                    return false;
                }
                return true;
            }
        });
        wv.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int rq, int rs, Intent d) {
        if (rq == 1 && fileCb != null) {
            Uri[] res = WebChromeClient.FileChooserParams.parseResult(rs, d);
            if (res == null && rs == RESULT_OK && d != null && d.getData() != null) {
                res = new Uri[]{d.getData()};
            }
            fileCb.onReceiveValue(res);
            fileCb = null;
        } else if (rq == SAVE_REQUEST) {
            final String cb = saveCallback;
            saveCallback = null;
            if (rs == RESULT_OK && d != null && d.getData() != null) {
                try {
                    saveStream = getContentResolver().openOutputStream(d.getData(), "w");
                    if (saveStream == null) throw new Exception("Tidak dapat membuka file tujuan");
                    callSaveCallback(cb, true, "ready");
                } catch (Exception e) {
                    closeSaveStream();
                    callSaveCallback(cb, false, String.valueOf(e.getMessage()));
                }
            } else {
                callSaveCallback(cb, false, "Penyimpanan dibatalkan");
            }
        }
    }

    private void callSaveCallback(String cb, boolean ok, String message) {
        if (cb == null) return;
        final String js = "window['" + cb + "'](" + ok + "," + JSONObject.quote(message) + ")";
        runOnUiThread(() -> wv.evaluateJavascript(js, null));
    }

    private void closeSaveStream() {
        try { if (saveStream != null) saveStream.close(); } catch (Exception ignored) {}
        saveStream = null;
    }

    private class Bridge {
        @JavascriptInterface
        public void createSaveDocument(String filename, String cb) {
            runOnUiThread(() -> {
                try {
                    saveCallback = cb;
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/octet-stream");
                    intent.putExtra(Intent.EXTRA_TITLE, filename);
                    startActivityForResult(intent, SAVE_REQUEST);
                } catch (Exception e) {
                    saveCallback = null;
                    callSaveCallback(cb, false, String.valueOf(e.getMessage()));
                }
            });
        }

        @JavascriptInterface
        public void writeSaveChunk(String base64, String cb) {
            try {
                if (saveStream == null) throw new Exception("File tujuan belum dibuka");
                byte[] data = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                saveStream.write(data);
                callSaveCallback(cb, true, "ok");
            } catch (Exception e) {
                callSaveCallback(cb, false, String.valueOf(e.getMessage()));
            }
        }

        @JavascriptInterface
        public void finishSave(String cb) {
            try {
                if (saveStream == null) throw new Exception("File tujuan tidak tersedia");
                saveStream.flush();
                closeSaveStream();
                callSaveCallback(cb, true, "saved");
            } catch (Exception e) {
                closeSaveStream();
                callSaveCallback(cb, false, String.valueOf(e.getMessage()));
            }
        }

        @JavascriptInterface
        public void exec(final String cmd, final String cb) {
            new Thread(() -> run(cmd, cb)).start();
        }
    }

    private void run(String cmd, String cb) {
        int code = -1;
        String out = "", err = "";
        try {
            final Process p = Runtime.getRuntime().exec("su");
            final ByteArrayOutputStream eb = new ByteArrayOutputStream();
            Thread et = new Thread(() -> copy(p.getErrorStream(), eb));
            et.start();
            OutputStream os = p.getOutputStream();
            os.write((cmd + "\nexit\n").getBytes("UTF-8"));
            os.flush();
            ByteArrayOutputStream ob = new ByteArrayOutputStream();
            copy(p.getInputStream(), ob);
            code = p.waitFor();
            et.join();
            out = ob.toString("UTF-8");
            err = eb.toString("UTF-8");
        } catch (Exception e) {
            err = String.valueOf(e.getMessage());
        }
        final String js = "window['" + cb + "'](" + code + "," + JSONObject.quote(out) + "," + JSONObject.quote(err) + ")";
        runOnUiThread(() -> wv.evaluateJavascript(js, null));
    }

    private static void copy(InputStream in, ByteArrayOutputStream o) {
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        } catch (Exception ignored) {
        }
    }
}