package com.dev.manager;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

@CapacitorPlugin(name = "ClaudePlugin")
public class ClaudePlugin extends Plugin {
  private final WebView[] views = new WebView[3];
  private int current = -1;
  private boolean isolated = true;
  private static final String HOOK = "(function(){if(window.__devHook)return;window.__devHook=1;window.__blobs={};"
    + "var c=URL.createObjectURL;URL.createObjectURL=function(b){var u=c.call(URL,b);window.__blobs[u]=b;return u};"
    + "var o=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){if(this.download)window.__lastDl=this.download;return o.apply(this,arguments)};"
    + "document.addEventListener('click',function(e){var a=e.target.closest&&e.target.closest('a[download]');if(a)window.__lastDl=a.download},true)})();";

  public class Bridge {
    @JavascriptInterface public void file(String name, String mime, String b64) {
      JSObject o = new JSObject(); o.put("name", name); o.put("mime", mime); o.put("b64", b64);
      notifyListeners("download", o);
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private WebView get(int i) {
    if (views[i] != null) return views[i];
    final WebView w = new WebView(getActivity());
    if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
      WebViewCompat.setProfile(w, "acct" + (i + 1));
    } else { isolated = false; }
    WebSettings s = w.getSettings();
    s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
    CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
    w.addJavascriptInterface(new Bridge(), "AndroidDev");
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
      androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, HOOK, new HashSet<>(Arrays.asList("*")));
    }
    w.setDownloadListener((url, ua, cd, mime, len) -> grab(w, url, cd, mime));
    w.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl(); String h = u.getHost() == null ? "" : u.getHost();
        if (h.endsWith("claude.ai") || h.endsWith("claude.com") || h.endsWith("anthropic.com")) return false;
        try { getActivity().startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) {}
        return true;
      }
      @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap b) { v.evaluateJavascript(HOOK, null); }
      @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(HOOK, null); }
    });
    w.setVisibility(View.GONE);
    ((ViewGroup) getBridge().getWebView().getParent()).addView(w, new ViewGroup.MarginLayoutParams(-1, -1));
    w.loadUrl("https://claude.ai/new");
    views[i] = w;
    return w;
  }

  private void grab(WebView w, String url, String cd, String mime) {
    String guess = URLUtil.guessFileName(url, cd, mime);
    String js = "(async function(){try{var n=window.__lastDl||" + JSONObject.quote(guess) + ";window.__lastDl=null;"
      + "var u=" + JSONObject.quote(url) + ";var b=(window.__blobs&&window.__blobs[u])?window.__blobs[u]:await (await fetch(u,{credentials:'include'})).blob();"
      + "var f=new FileReader();f.onload=function(){AndroidDev.file(n,b.type||" + JSONObject.quote(mime == null ? "" : mime)
      + ",String(f.result).split(',')[1])};f.readAsDataURL(b)}catch(e){AndroidDev.file('ERROR:'+e,'','')}})()";
    w.post(() -> w.evaluateJavascript(js, null));
  }

  @PluginMethod public void show(PluginCall call) {
    final int i = Math.max(1, Math.min(3, call.getInt("account", 1))) - 1;
    final double top = call.getDouble("top", 0.0), h = call.getDouble("height", 400.0);
    getActivity().runOnUiThread(() -> {
      float d = getActivity().getResources().getDisplayMetrics().density;
      for (WebView v : views) if (v != null) v.setVisibility(View.GONE);
      WebView w = get(i);
      ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) w.getLayoutParams();
      lp.topMargin = (int) (top * d); lp.height = (int) (h * d); lp.width = -1;
      w.setLayoutParams(lp); w.setVisibility(View.VISIBLE); w.bringToFront(); current = i;
      JSObject r = new JSObject(); r.put("isolated", isolated); call.resolve(r);
    });
  }

  @PluginMethod public void hide(PluginCall call) {
    getActivity().runOnUiThread(() -> { for (WebView v : views) if (v != null) v.setVisibility(View.GONE); call.resolve(); });
  }

  @PluginMethod public void load(PluginCall call) {
    final String u = call.getString("url", "");
    final int i = Math.max(1, Math.min(3, call.getInt("account", 1))) - 1;
    getActivity().runOnUiThread(() -> { if (u.startsWith("http")) get(i).loadUrl(u); call.resolve(); });
  }

  @PluginMethod public void warm(PluginCall call) {
    final JSONArray a = call.getArray("accounts");
    getActivity().runOnUiThread(() -> {
      try { for (int k = 0; a != null && k < a.length(); k++) get(Math.max(1, Math.min(3, a.getInt(k))) - 1); } catch (Exception e) {}
      call.resolve();
    });
  }
}
