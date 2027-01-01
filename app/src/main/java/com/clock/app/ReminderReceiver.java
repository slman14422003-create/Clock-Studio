package com.clock.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        final int id = i.getIntExtra("id", 0);
        final Context app = c.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                for (Reminders.Item r : Reminders.list(app)) {
                    if (r.id != id || !r.on) continue;
                    Reminders.show(app, r);
                    Reminders.schedule(app, r);
                }
            } finally {
                pending.finish();
            }
        }).start();
    }
}
