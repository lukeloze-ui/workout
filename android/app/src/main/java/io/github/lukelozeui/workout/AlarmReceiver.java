package io.github.lukelozeui.workout;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        String routineId = intent.getStringExtra("routineId");
        String name = intent.getStringExtra("name");
        if (routineId == null) {
            // Boot, app update or clock change.
            AlarmStore.restore(context);
        } else if (AlarmStore.FIRE.equals(action)) {
            AlarmStore.show(context, routineId, name, true);
        } else if (AlarmStore.SNOOZE.equals(action)) {
            AlarmStore.snooze(context, routineId, name, 5);
        } else if (AlarmStore.QUIET.equals(action) && AlarmStore.isShowing(context, routineId)) {
            AlarmStore.show(context, routineId, name, false);
        }
    }
}
