package io.github.lukelozeui.workout;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(AlarmsPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
