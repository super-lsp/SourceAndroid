package com.sourceandroid;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/** Snapshot of local addresses. Interface names are hints, never proof of a specific VPN app. */
final class LanNetwork {
    final String ip;
    final String label;
    final boolean vpn;
    private final int rank;

    private LanNetwork(String ip, String label, int rank) {
        this.ip = ip;
        this.label = label;
        this.rank = rank;
        this.vpn = rank == 0;
    }

    @SuppressWarnings("deprecation") // A one-shot list, without registering a permanent callback.
    static List<LanNetwork> list(Context context) {
        List<LanNetwork> result = new ArrayList<>();
        try {
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm != null) {
                for (Network network : cm.getAllNetworks()) {
                    LinkProperties links = cm.getLinkProperties(network);
                    if (links == null) continue;
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    boolean vpn = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                    boolean wifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                    boolean mobile = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
                    for (LinkAddress link : links.getLinkAddresses()) {
                        add(result, link.getAddress(), links.getInterfaceName(), vpn, wifi, mobile);
                    }
                }
            }
        } catch (RuntimeException unavailable) {
            // Network state may be restricted. The interface snapshot can still be useful.
        }

        // Hotspot and tunnel interfaces may be absent from ConnectivityManager.
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface net = interfaces.nextElement();
                try {
                    if (!net.isUp() || net.isLoopback()) continue;
                    Enumeration<InetAddress> addresses = net.getInetAddresses();
                    while (addresses.hasMoreElements()) {
                        add(result, addresses.nextElement(), net.getName(), false, false, false);
                    }
                } catch (SocketException | SecurityException unavailable) {
                    // An interface can disappear during enumeration.
                }
            }
        } catch (SocketException | RuntimeException unavailable) {
            // Keep any addresses already obtained. Manual entry also works with an empty list.
        }
        return result;
    }

    static void add(List<LanNetwork> result, InetAddress address, String name,
                    boolean vpn, boolean wifi, boolean mobile) {
        if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) return;
        int first = address.getAddress()[0] & 255;
        if (first == 0 || first >= 224) return;

        String nick = name == null ? "" : name.toLowerCase(Locale.ROOT);
        vpn |= nick.matches("(tun|tap|zt|wg|vpn|utun|tailscale|wireguard).*");
        wifi |= nick.matches("(wlan|wifi|ap|swlan|softap|p2p).*");
        mobile |= nick.matches("(rmnet|ccmni|pdp|wwan).*");
        int rank = vpn ? 0 : wifi ? 1 : mobile ? 3 : 2;
        String label = vpn ? "虚拟网络 / VPN" : wifi ? "Wi-Fi / 热点" : mobile ? "移动网络" : "本机网络";
        if (!nick.isEmpty()) label += " · " + name;

        String ip = address.getHostAddress();
        for (int i = 0; i < result.size(); i++) {
            LanNetwork known = result.get(i);
            if (!known.ip.equals(ip)) continue;
            if (known.rank <= rank) return;
            result.remove(i);
            break;
        }
        int position = 0;
        while (position < result.size() && result.get(position).rank <= rank) position++;
        result.add(position, new LanNetwork(ip, label, rank));
    }
}
