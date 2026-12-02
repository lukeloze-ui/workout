package io.github.lukelozeui.workout;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Stores pending alarms so they survive restarts, and schedules and shows them. */
final class AlarmStore {
    static final String FIRE = "workout.FIRE";
    static final String SNOOZE = "workout.SNOOZE";
    static final String QUIET = "workout.QUIET";
    private static final String RING_CHANNEL = "alarm";
    private static final String QUIET_CHANNEL = "missed";
    /** How long the alarm rings before it is replaced by a silent notification. */
    private static final long RING_MS = 2 * 60 * 1000L;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("alarms", Context.MODE_PRIVATE);
    }

    private static JSONObject read(Context c, String key) {
        try {
            return new JSONObject(prefs(c).getString(key, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static void write(Context c, String key, JSONObject value) {
        prefs(c).edit().putString(key, value.toString()).apply();
    }

    private static Intent receiverIntent(Context c, String action, String key, String routineId, String name) {
        return new Intent(c, AlarmReceiver.class)
            .setAction(action)
            .setData(Uri.parse("workout://" + Uri.encode(key)))
            .putExtra("routineId", routineId)
            .putExtra("name", name);
    }

    private static PendingIntent broadcast(Context c, Intent i) {
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent open(Context c, String what, String routineId, String name) {
        Intent i = new Intent(c, MainActivity.class)
            .setAction("workout.OPEN." + what)
            .setData(Uri.parse("workout://" + what + "/" + Uri.encode(routineId)))
            .putExtra("what", what)
            .putExtra("routineId", routineId)
            .putExtra("name", name)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean canBeExact(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
    }

    private static void schedule(Context c, String key, JSONObject a) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent fire = broadcast(c, receiverIntent(c, FIRE, key, a.optString("routineId"), a.optString("name")));
        long at = a.optLong("at");
        if (canBeExact(c)) {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, open(c, "sheet", a.optString("routineId"), a.optString("name"))), fire);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
        }
    }

    private static void unschedule(Context c, String key) {
        c.getSystemService(AlarmManager.class).cancel(broadcast(c, receiverIntent(c, FIRE, key, "", "")));
    }

    /** Replaces the timetable. Snoozes are kept unless their routine is listed in drop. */
    static synchronized void replace(Context c, JSONArray alarms, JSONArray drop) throws JSONException {
        JSONObject old = read(c, "main");
        for (java.util.Iterator<String> it = old.keys(); it.hasNext(); ) unschedule(c, it.next());
        JSONObject next = new JSONObject();
        long now = System.currentTimeMillis();
        for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.getJSONObject(i);
            if (a.optLong("at") <= now) continue;
            next.put(a.getString("key"), a);
            schedule(c, a.getString("key"), a);
        }
        write(c, "main", next);
        for (int i = 0; i < drop.length(); i++) clear(c, drop.getString(i));
    }

    /** Removes the notification, quiet follow-up and any snooze for one routine. */
    static synchronized void clear(Context c, String routineId) {
        dismiss(c, routineId);
        String key = "snooze|" + routineId;
        unschedule(c, key);
        JSONObject snoozes = read(c, "snooze");
        snoozes.remove(key);
        write(c, "snooze", snoozes);
    }

    static void dismiss(Context c, String routineId) {
        c.getSystemService(NotificationManager.class).cancel(routineId, 1);
        c.getSystemService(AlarmManager.class).cancel(broadcast(c, receiverIntent(c, QUIET, "quiet|" + routineId, "", "")));
    }

    static synchronized void snooze(Context c, String routineId, String name, int minutes) {
        clear(c, routineId);
        String key = "snooze|" + routineId;
        try {
            JSONObject a = new JSONObject()
                .put("key", key)
                .put("routineId", routineId)
                .put("name", name)
                .put("at", System.currentTimeMillis() + minutes * 60000L);
            JSONObject snoozes = read(c, "snooze");
            snoozes.put(key, a);
            write(c, "snooze", snoozes);
            schedule(c, key, a);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Alarms are lost on reboot and app update, so set them again. */
    static synchronized void restore(Context c) {
        long now = System.currentTimeMillis();
        for (String store : new String[] { "main", "snooze" }) {
            JSONObject all = read(c, store);
            Set<String> keys = new HashSet<>();
            for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) keys.add(it.next());
            for (String key : keys) {
                JSONObject a = all.optJSONObject(key);
                if (a != null && a.optLong("at") > now) schedule(c, key, a);
            }
        }
    }

    private static void channels(NotificationManager nm) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ring = new NotificationChannel(RING_CHANNEL, "Workout alarms", NotificationManager.IMPORTANCE_HIGH);
        ring.setSound(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        );
        ring.enableVibration(true);
        ring.setVibrationPattern(new long[] { 0, 500, 300, 500 });
        nm.createNotificationChannel(ring);
        nm.createNotificationChannel(new NotificationChannel(QUIET_CHANNEL, "Missed workout alarms", NotificationManager.IMPORTANCE_LOW));
    }

    static void show(Context c, String routineId, String name, boolean ring) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        channels(nm);
        Intent snooze = receiverIntent(c, SNOOZE, "action|" + routineId, routineId, name);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, ring ? RING_CHANNEL : QUIET_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Time for " + name)
            .setContentText(ring ? "Start, snooze, or tap for more" : "Alarm not answered")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(ring ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open(c, "sheet", routineId, name))
            .setAutoCancel(true)
            .addAction(0, "Start", open(c, "start", routineId, name))
            .addAction(0, "Snooze 5m", broadcast(c, snooze))
            .addAction(0, "Snooze / skip", open(c, "sheet", routineId, name));
        if (ring) {
            b.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), android.media.AudioManager.STREAM_ALARM);
            b.setVibrate(new long[] { 0, 500, 300, 500 });
        }
        Notification n = b.build();
        // Insistent repeats the sound until the notification is answered or cancelled.
        if (ring) n.flags |= Notification.FLAG_INSISTENT;
        // Cancel first so the quiet version does not inherit the ringing one.
        nm.cancel(routineId, 1);
        try {
            nm.notify(routineId, 1, n);
        } catch (SecurityException e) {
            return; // Notification permission was refused.
        }
        if (ring) {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            long at = System.currentTimeMillis() + RING_MS;
            PendingIntent quiet = broadcast(c, receiverIntent(c, QUIET, "quiet|" + routineId, routineId, name));
            // Exact when allowed: an inexact alarm can be held back in Doze and leave it ringing.
            if (canBeExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, quiet);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, quiet);
        }
    }

    static boolean isShowing(Context c, String routineId) {
        for (android.service.notification.StatusBarNotification n : c.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (routineId.equals(n.getTag())) return true;
        }
        return false;
    }
}
