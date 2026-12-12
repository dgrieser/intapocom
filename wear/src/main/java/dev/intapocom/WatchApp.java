package dev.intapocom;

import android.app.Application;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;

import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;

public final class WatchApp extends Application implements IntercomService.NetworkOwner {
    private volatile Network wifi;
    private ConnectivityManager.NetworkCallback request;

    @Override public void onCreate() {
        super.onCreate();
        // Keep Play services on its own route. Only camera sockets and their
        // host lookups use the watch's local Wi-Fi network.
        Tapo.connector = (socket, host, port, timeout) -> {
            Network local = wifi;
            if (local == null) throw new NoRouteToHostException("Waiting for Wi-Fi");
            local.bindSocket(socket);
            socket.connect(new InetSocketAddress(local.getByName(host), port), timeout);
        };
    }

    boolean ready() { return wifi != null; }

    @Override public void requestWifi() {
        if (request != null) return;
        request = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                if (request == this) wifi = network;
            }
            @Override public void onLost(Network network) {
                if (request == this && network.equals(wifi)) wifi = null;
            }
        };
        try {
            getSystemService(ConnectivityManager.class).requestNetwork(
                    new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                    request, new Handler(Looper.getMainLooper()));
        } catch (RuntimeException unavailable) {
            request = null;
        }
    }

    @Override public void releaseWifi() {
        if (request != null) getSystemService(ConnectivityManager.class).unregisterNetworkCallback(request);
        request = null;
        wifi = null;
    }
}
