package com.kirdev.pulsedeckpanel.legacy;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public final class LegacyStartupReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        SharedPreferences settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        boolean background = settings.getBoolean("background", true);
        boolean openOnUnlock = settings.getBoolean("open_on_unlock", false);
        boolean paired = new LegacyPairingStore(context).active() != null;
        if (!paired) return;

        if (background && (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_USER_PRESENT.equals(action))) {
            LegacyBackgroundService.start(context);
        }
        if (Intent.ACTION_USER_PRESENT.equals(action) && background && openOnUnlock) {
            Intent open = new Intent(context, LegacyActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(open);
        }
    }
}
