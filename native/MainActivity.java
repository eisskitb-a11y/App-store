package com.dev.manager;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
public class MainActivity extends BridgeActivity {
  @Override public void onCreate(Bundle b) { registerPlugin(ClaudePlugin.class); super.onCreate(b); }
}
