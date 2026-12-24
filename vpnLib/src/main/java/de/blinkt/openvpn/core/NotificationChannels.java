/*
 * Copyright (c) 2012-2016 Arne Schwabe
 * Distributed under the GNU GPL v2 with additional terms. For full terms see the file doc/LICENSE.txt
 */

package de.blinkt.openvpn.core;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

import de.blinkt.openvpn.R;

/**
 * OpenCloak: upstream creates these channels in its Application class. Creating them from the
 * service means the host app does not have to use that class.
 */
final class NotificationChannels {
    private NotificationChannels() {
    }

    static void create(Context context) {
        add(context, OpenVPNService.NOTIFICATION_CHANNEL_BG_ID, R.string.channel_name_background,
                R.string.channel_description_background, NotificationManager.IMPORTANCE_MIN);
        add(context, OpenVPNService.NOTIFICATION_CHANNEL_NEWSTATUS_ID, R.string.channel_name_status,
                R.string.channel_description_status, NotificationManager.IMPORTANCE_LOW);
        add(context, OpenVPNService.NOTIFICATION_CHANNEL_USERREQ_ID, R.string.channel_name_userreq,
                R.string.channel_description_userreq, NotificationManager.IMPORTANCE_HIGH);
    }

    private static void add(Context context, String id, int name, int description, int importance) {
        NotificationChannel channel = new NotificationChannel(id, context.getString(name), importance);
        channel.setDescription(context.getString(description));
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
}
