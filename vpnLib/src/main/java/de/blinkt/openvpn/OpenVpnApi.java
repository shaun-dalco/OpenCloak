package de.blinkt.openvpn;

import android.content.Context;
import android.content.Intent;
import android.os.RemoteException;
import android.text.TextUtils;

import java.io.IOException;
import java.io.StringReader;

import de.blinkt.openvpn.core.ConfigParser;
import de.blinkt.openvpn.core.OpenVPNService;
import de.blinkt.openvpn.core.Preferences;
import de.blinkt.openvpn.core.ProfileManager;
import de.blinkt.openvpn.core.VPNLaunchHelper;

/** OpenCloak's entry point to the OpenVPN library. */
public class OpenVpnApi {

    /**
     * Connects to a server, replacing any running connection. The caller must already hold the VPN
     * permission, see {@link android.net.VpnService#prepare}.
     *
     * @param inlineConfig contents of an .ovpn file
     * @param name         shown in the notification
     * @throws RemoteException if the config cannot be used
     */
    public static void startVpn(Context context, String inlineConfig, String name, String userName, String pw) throws RemoteException {
        if (TextUtils.isEmpty(inlineConfig)) throw new RemoteException("config is empty");

        VpnProfile vp;
        try {
            ConfigParser cp = new ConfigParser();
            cp.parseConfig(new StringReader(inlineConfig));
            vp = cp.convertProfile();
        } catch (IOException | ConfigParser.ConfigParseError e) {
            throw new RemoteException(e.getMessage());
        }

        vp.mName = name;
        int problem = vp.checkProfile(context);
        if (problem != R.string.no_error_found) {
            throw new RemoteException(context.getString(problem));
        }
        vp.mProfileCreator = context.getPackageName();
        vp.mUsername = userName;
        vp.mPassword = pw;

        ProfileManager.setTemporaryProfile(context, vp);
        // Lets Android's own "Always-on VPN" setting start the last used server
        Preferences.getDefaultSharedPreferences(context).edit()
                .putString("alwaysOnVpn", vp.getUUIDString()).apply();
        VPNLaunchHelper.startOpenVpn(vp, context, "OpenCloak", true);
    }

    /** Disconnects, or cancels a connection attempt. Does nothing when the VPN is not running. */
    public static void stopVpn(Context context) {
        context.startService(new Intent(context, OpenVPNService.class)
                .setAction(OpenVPNService.DISCONNECT_VPN));
    }
}
