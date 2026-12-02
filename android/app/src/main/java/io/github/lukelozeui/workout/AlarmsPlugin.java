package io.github.lukelozeui.workout;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.view.WindowManager;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Bridge for alarms, plus the few browser features Android's WebView lacks. */
@CapacitorPlugin(name = "Alarms")
public class AlarmsPlugin extends Plugin {
    private TextToSpeech tts;
    private boolean ttsReady;
    private JSObject opened;

    @Override
    public void load() {
        tts = new TextToSpeech(getContext(), status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) tts.setLanguage(Locale.UK);
        });
        take(getActivity().getIntent());
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        if (take(intent)) notifyListeners("opened", new JSObject());
    }

    @Override
    protected void handleOnDestroy() {
        if (tts != null) tts.shutdown();
    }

    /** Remembers which notification button opened the app, until the page asks for it. */
    private boolean take(Intent intent) {
        if (intent == null || intent.getStringExtra("what") == null) return false;
        // Relaunching from Recents repeats the old intent; ignore that.
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false;
        String routineId = intent.getStringExtra("routineId");
        opened = new JSObject();
        opened.put("what", intent.getStringExtra("what"));
        opened.put("routineId", routineId);
        opened.put("name", intent.getStringExtra("name"));
        intent.removeExtra("what");
        AlarmStore.dismiss(getContext(), routineId);
        return true;
    }

    @PluginMethod
    public void opened(PluginCall call) {
        JSObject result = new JSObject();
        if (opened != null) result.put("opened", opened);
        opened = null;
        call.resolve(result);
    }

    @PluginMethod
    public void sync(PluginCall call) {
        try {
            AlarmStore.replace(getContext(), call.getArray("alarms", new JSArray()), call.getArray("drop", new JSArray()));
            status(call);
        } catch (Exception e) {
            call.reject("Could not set alarms", e);
        }
    }

    @PluginMethod
    public void snooze(PluginCall call) {
        AlarmStore.snooze(getContext(), call.getString("routineId"), call.getString("name"), Math.max(1, call.getInt("minutes", 5)));
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject result = new JSObject();
        result.put("notifications", NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
        result.put("exact", AlarmStore.canBeExact(getContext()));
        call.resolve(result);
    }

    @PluginMethod
    public void askPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33) {
            ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.POST_NOTIFICATIONS }, 1);
        }
        call.resolve();
    }

    @PluginMethod
    public void speak(PluginCall call) {
        if (ttsReady) tts.speak(call.getString("text", ""), TextToSpeech.QUEUE_FLUSH, null, "cue");
        call.resolve();
    }

    @PluginMethod
    public void keepScreen(PluginCall call) {
        boolean on = call.getBoolean("on", false);
        getActivity().runOnUiThread(() -> {
            if (on) getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            call.resolve();
        });
    }

    /** Writes a backup to Downloads (app-specific storage before Android 10). */
    @PluginMethod
    public void saveFile(PluginCall call) {
        String name = call.getString("name", "workout-backup.json");
        byte[] data = call.getString("data", "").getBytes(StandardCharsets.UTF_8);
        try {
            OutputStream out;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContext().getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                out = getContext().getContentResolver().openOutputStream(uri);
            } else {
                out = new FileOutputStream(new File(getContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), name));
            }
            try (OutputStream o = out) {
                o.write(data);
            }
            call.resolve();
        } catch (Exception e) {
            call.reject("Could not save the file", e);
        }
    }
}
