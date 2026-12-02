package com.dev.manager;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ConcurrentLinkedQueue;

public class ClaudeHost {
  private final Activity act;
  private final WebView main;
  private final WebView[] views = new WebView[3];
  private final boolean isolated;
  private int current = -1;
  private final ConcurrentLinkedQueue<String> q = new ConcurrentLinkedQueue<>();

  private static final String HOOK = "(function(){if(window.__devHook)return;window.__devHook=1;window.__blobs={};"
    + "var c=URL.createObjectURL;URL.createObjectURL=function(b){var u=c.call(URL,b);window.__blobs[u]=b;return u};"
    + "var o=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){if(this.download)window.__lastDl=this.download;return o.apply(this,arguments)};"
    + "document.addEventListener('click',function(e){var a=e.target.closest&&e.target.closest('a[download]');if(a)window.__lastDl=a.download},true)})();";

  public ClaudeHost(Activity a, WebView m) {
    act = a; main = m;
    isolated = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
    main.addJavascriptInterface(new Api(), "AndroidClaude");
  }

  private int idx(int account) { return Math.max(1, Math.min(3, account)) - 1; }

  public class Api {
    @JavascriptInterface public String show(final int account, final double top, final double height) {
      act.runOnUiThread(() -> doShow(account, top, height));
      return isolated ? "1" : "0";
    }
    @JavascriptInterface public void hide() {
      act.runOnUiThread(() -> { for (WebView v : views) if (v != null) v.setVisibility(View.GONE); });
    }
    @JavascriptInterface public void load(final int account, final String url) {
      act.runOnUiThread(() -> { if (url != null && url.startsWith("http")) get(idx(account)).loadUrl(url); });
    }
    @JavascriptInterface public void warm(final String csv) {
      act.runOnUiThread(() -> {
        if (csv == null) return;
        for (String s : csv.split(",")) {
          try { get(idx(Integer.parseInt(s.trim()))); } catch (Exception e) { }
        }
      });
    }
    @JavascriptInterface public String next() { String s = q.poll(); return s == null ? "" : s; }
  }

  public class Page {
    @JavascriptInterface public void file(String name, String mime, String b64) {
      try {
        JSONObject o = new JSONObject();
        o.put("name", name); o.put("mime", mime); o.put("b64", b64);
        q.add(o.toString());
      } catch (Exception e) { return; }
      main.post(() -> main.evaluateJavascript("window.__dl&&window.__dl()", null));
    }
  }

  private void doShow(int account, double top, double height) {
    int i = idx(account);
    float d = act.getResources().getDisplayMetrics().density;
    for (WebView v : views) if (v != null) v.setVisibility(View.GONE);
    WebView w = get(i);
    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) w.getLayoutParams();
    lp.topMargin = (int) (top * d);
    lp.height = (int) (height * d);
    lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
    w.setLayoutParams(lp);
    w.setVisibility(View.VISIBLE);
    w.bringToFront();
    current = i;
  }

  @SuppressLint("SetJavaScriptEnabled")
  private WebView get(int i) {
    if (views[i] != null) return views[i];
    final WebView w = new WebView(act);
    if (isolated) WebViewCompat.setProfile(w, "acct" + (i + 1));
    WebSettings s = w.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
    CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
    w.addJavascriptInterface(new Page(), "AndroidDev");
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
      WebViewCompat.addDocumentStartJavaScript(w, HOOK, new HashSet<>(Arrays.asList("*")));
    }
    w.setDownloadListener((url, ua, cd, mime, len) -> grab(w, url, cd, mime));
    w.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl();
        String h = u.getHost() == null ? "" : u.getHost();
        if (h.endsWith("claude.ai") || h.endsWith("claude.com") || h.endsWith("anthropic.com")) return false;
        try { act.startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
        return true;
      }
      @Override public void onPageStarted(WebView v, String url, Bitmap b) { v.evaluateJavascript(HOOK, null); }
      @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(HOOK, null); }
    });
    w.setVisibility(View.GONE);
    ((ViewGroup) main.getParent()).addView(w, new ViewGroup.MarginLayoutParams(-1, -1));
    w.loadUrl("https://claude.ai/new");
    views[i] = w;
    return w;
  }

  private void grab(final WebView w, String url, String cd, String mime) {
    String guess = URLUtil.guessFileName(url, cd, mime);
    final String js = "(async function(){try{var n=window.__lastDl||" + JSONObject.quote(guess) + ";window.__lastDl=null;"
      + "var u=" + JSONObject.quote(url) + ";var b=(window.__blobs&&window.__blobs[u])?window.__blobs[u]:await (await fetch(u,{credentials:'include'})).blob();"
      + "var f=new FileReader();f.onload=function(){AndroidDev.file(n,b.type||" + JSONObject.quote(mime == null ? "" : mime)
      + ",String(f.result).split(',')[1])};f.readAsDataURL(b)}catch(e){AndroidDev.file('ERROR:'+e,'','')}})()";
    w.post(() -> w.evaluateJavascript(js, null));
  }
}
