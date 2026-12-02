package com.dev.manager;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
public class MainActivity extends BridgeActivity {
  private ClaudeHost host;
  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    host = new ClaudeHost(this, getBridge().getWebView());
  }
}
