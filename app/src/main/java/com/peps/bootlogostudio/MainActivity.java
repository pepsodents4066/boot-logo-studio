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
                    startActivityForResult(p.createIntent(), 1);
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
            fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, d));
            fileCb = null;
        }
    }

    /** Jembatan JS ke shell root: perintah dikirim lewat stdin `su`, hasil dikembalikan ke callback JS. */
    private class Bridge {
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
