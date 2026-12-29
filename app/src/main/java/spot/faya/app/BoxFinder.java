package spot.faya.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Watches the phone's Wi-Fi and looks for a box on it.
 *
 * <p>Android keeps using mobile data for everything when a Wi-Fi has no internet, but an app may still use that Wi-Fi if
 * it asks for it. So this asks for "a Wi-Fi network", with or without the internet, and sends its own checks over it.
 * When someone presses Connect, it also asks Android to join a box's Wi-Fi. docs/design.md has the whole story.
 */
final class BoxFinder {

    /** Something on the phone that keeps apps from a box, which only its owner can change. */
    enum Hint { NONE, VPN, PRIVATE_DNS }

    /** Always called on the main thread. */
    interface Listener {
        void onNoWifi();

        /** No page may load anything from here until onFound: the app may be on a Wi-Fi that isn't a box's. */
        void onLooking();

        void onFound(Network network, String address);

        void onNotABox(Hint hint);

        void onLost();

        /** Someone pressed Connect, and Android may be asking them about it. No page may load anything. */
        void onJoining();

        /** They said no, or Android found no box's Wi-Fi, or couldn't join it. */
        void onNotJoined();
    }

    private static final int CONNECT_MS = 4000;
    private static final int READ_MS = 8000;
    /** A phone that has just joined may not be ready to look names up yet. */
    private static final int TRIES = 3;
    private static final int BETWEEN_TRIES_MS = 1500;
    private static final int NO_WIFI_AFTER_MS = 1500;
    private static final int MOST_BYTES = 512 * 1024;

    private final Context context;
    private final ConnectivityManager connectivity;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService looking = Executors.newSingleThreadExecutor();
    private final ExecutorService asking = Executors.newFixedThreadPool(Box.ADDRESSES.size());
    private final Runnable noWifi = this::sayNoWifi;

    /** The Wi-Fi in use: the one this app joined, or else the phone's own. */
    private Network wifi;
    /** The Wi-Fi that the phone is on, whoever chose it. */
    private Network phones;
    /** The Wi-Fi that this app joined because someone pressed Connect. The phone leaves it when the app lets go. */
    private Network joined;
    /** The wish to join, from the press until the Wi-Fi is gone or there's none. */
    private Join join;
    /** Counts the searches, so that an old one's answer is never used. Changed on the main thread only. */
    private volatile int search;

    BoxFinder(Context context, Listener listener) {
        this.context = context;
        this.connectivity = context.getSystemService(ConnectivityManager.class);
        this.listener = listener;
    }

    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            main.post(() -> {
                phones = network;
                follow();
            });
        }

        @Override
        public void onLost(Network network) {
            main.post(() -> {
                if (network.equals(phones)) {
                    phones = null;
                    follow();
                }
            });
        }
    };

    /** Android's answers to one press of Connect. An older press's answers no longer count. */
    private final class Join extends ConnectivityManager.NetworkCallback {
        @Override
        public void onAvailable(Network network) {
            main.post(() -> {
                if (join == this) {
                    joined = network;
                    wifi = network;
                    look();
                }
            });
        }

        @Override
        public void onLost(Network network) {
            main.post(() -> {
                if (join == this) {
                    // Without this, Android would ask about it again, or join it again, unasked.
                    letGo();
                    if (network.equals(phones)) {
                        phones = null;
                    }
                    follow();
                }
            });
        }

        @Override
        public void onUnavailable() {
            main.post(() -> {
                if (join == this) {
                    letGo();
                    wifi = phones;
                    listener.onNotJoined();
                }
            });
        }
    }

    /** Goes on with the Wi-Fi that's there now, if it's another one. */
    private void follow() {
        if (join != null && joined == null) {
            return; // Phones that can only be on one Wi-Fi leave theirs first, so wait for the answer.
        }
        Network now = joined != null ? joined : phones;
        if (Objects.equals(now, wifi)) {
            return;
        }
        wifi = now;
        if (now != null) {
            look();
        } else {
            search++;
            listener.onLost();
        }
    }

    void start() {
        listener.onLooking();
        main.postDelayed(noWifi, NO_WIFI_AFTER_MS);
        // Asking for a network, and not only watching, also keeps Android from dropping a Wi-Fi with no internet.
        NetworkRequest anyWifi = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();
        connectivity.requestNetwork(anyWifi, callback);
    }

    void stop() {
        search++;
        main.removeCallbacksAndMessages(null);
        letGo();
        connectivity.unregisterNetworkCallback(callback);
        looking.shutdownNow();
        asking.shutdownNow();
    }

    /** Whether the app can join a Wi-Fi itself. Before Android 10, only the phone's settings can. */
    boolean canJoin() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI);
    }

    /** Android joins nothing while Wi-Fi is off, and since Android 10 an app can't turn it on. */
    boolean wifiIsOn() {
        int state = Settings.Global.getInt(context.getContentResolver(), Settings.Global.WIFI_ON, 1);
        return state == 1 || state == 2; // 2: on, in airplane mode
    }

    /**
     * Asks Android to join a box's Wi-Fi, for this app only. Android asks the person about it, at least the first time.
     * Only ever call it because someone pressed Connect.
     */
    void join(String name) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return;
        }
        letGo();
        search++;
        main.removeCallbacks(noWifi);
        listener.onJoining();
        NetworkRequest boxWifi = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .setNetworkSpecifier(new WifiNetworkSpecifier.Builder().setSsid(name).build())
                .build();
        join = new Join();
        connectivity.requestNetwork(boxWifi, join);
    }

    void cancelJoin() {
        letGo();
        wifi = phones;
        look();
    }

    /** The phone leaves the Wi-Fi that this app joined, and goes back to its own. */
    private void letGo() {
        if (join != null) {
            connectivity.unregisterNetworkCallback(join);
            join = null;
            joined = null;
        }
    }

    boolean hasWifi() {
        return wifi != null;
    }

    /**
     * Whether the phone's browser can reach the public faya.spot. Other apps use the phone's main network, which is
     * mobile data while the box's Wi-Fi has no internet, unless mobile data is off.
     *
     * @param address the box that the phone is on now, or null
     */
    boolean browserHasInternet(String address) {
        Network main = connectivity.getActiveNetwork();
        NetworkCapabilities can = main == null ? null : connectivity.getNetworkCapabilities(main);
        if (can == null || !can.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            return false;
        }
        // A box can answer Android's check for the internet itself, so that phones stay on its Wi-Fi.
        return !(main.equals(wifi) && Box.hidesPublicSite(address));
    }

    /** Looks for a box on the Wi-Fi the phone is on now. */
    void look() {
        main.removeCallbacks(noWifi);
        if (wifi == null) {
            sayNoWifi();
            return;
        }
        int number = ++search;
        Network network = wifi;
        listener.onLooking();
        // From here on, everything in this app, its pages too, goes over this Wi-Fi. Other apps aren't touched.
        // It's before the search, since an app that's still bound to a Wi-Fi that's gone can't open any connection.
        if (!connectivity.bindProcessToNetwork(network)) {
            listener.onNotABox(Hint.VPN);
            return;
        }
        looking.execute(() -> lookOn(network, number));
    }

    private void sayNoWifi() {
        if (wifi == null) {
            listener.onNoWifi();
        }
    }

    private void lookOn(Network network, int number) {
        for (int i = 0; i < TRIES && number == search; i++) {
            if (i > 0) {
                try {
                    Thread.sleep(BETWEEN_TRIES_MS);
                } catch (InterruptedException e) {
                    return;
                }
            }
            String address = askAll(network);
            if (address != null) {
                tell(number, () -> listener.onFound(network, address));
                return;
            }
        }
        Hint hint = hint(network);
        tell(number, () -> listener.onNotABox(hint));
    }

    private void tell(int number, Runnable news) {
        main.post(() -> {
            if (number == search) {
                news.run();
            }
        });
    }

    /** Asks every address at once, since a wrong one can take seconds to fail, and takes the best that answered. */
    private String askAll(Network network) {
        List<Future<Boolean>> answers = new ArrayList<>();
        for (String address : Box.ADDRESSES) {
            answers.add(asking.submit(() -> isBox(network, address)));
        }
        String found = null;
        for (int i = 0; i < answers.size(); i++) {
            if (found != null) {
                answers.get(i).cancel(true);
                continue;
            }
            try {
                if (answers.get(i).get()) {
                    found = Box.ADDRESSES.get(i);
                }
            } catch (ExecutionException e) {
                // No answer there: try the next.
            } catch (InterruptedException e) {
                return null;
            }
        }
        return found;
    }

    private static boolean isBox(Network network, String address) throws IOException {
        // The network looks the name up and carries the answer, whatever the phone uses for everything else.
        HttpURLConnection connection =
                (HttpURLConnection) network.openConnection(new URL(Box.checkPage(address)));
        try {
            connection.setConnectTimeout(CONNECT_MS);
            connection.setReadTimeout(READ_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            int status = connection.getResponseCode();
            return status == 200 && Box.isMenu(status, read(connection.getInputStream()));
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[8192];
        int count;
        while (out.size() < MOST_BYTES && (count = in.read(part)) != -1) {
            out.write(part, 0, count);
        }
        return out.toString("UTF-8");
    }

    private Hint hint(Network network) {
        NetworkCapabilities phone = connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
        if (phone != null && phone.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return Hint.VPN;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            LinkProperties link = connectivity.getLinkProperties(network);
            // Set only when someone chose a private DNS provider, which a box's Wi-Fi can't reach.
            if (link != null && link.getPrivateDnsServerName() != null) {
                return Hint.PRIVATE_DNS;
            }
        }
        return Hint.NONE;
    }
}
