package spot.faya.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Network;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Saves files from the box where the person chooses.
 *
 * <p>Android's own downloader (DownloadManager) runs outside the app, so it would look for the box on mobile data. This
 * gets the file itself, over the box's Wi-Fi. One file at a time, while the app is open.
 */
final class FileSaver {

    private static final String UNKNOWN_TYPE = "application/octet-stream";
    private static final int CONNECT_MS = 15000;
    private static final int READ_MS = 60000;
    private static final int MOST_REDIRECTS = 5;

    private static final class Job {
        final String url;
        final String agent;
        final String name;
        final String type;
        /** The page that made the file, for a file that's in the page and not on the box. */
        final WebView page;
        Uri place;
        /** Held here because Android closes a port that nothing holds. */
        WebMessagePort port;
        volatile boolean cancelled;

        Job(String url, String agent, String name, String type, WebView page) {
            this.url = url;
            this.agent = agent;
            this.name = name;
            this.type = type;
            this.page = page;
        }
    }

    private final Activity activity;
    private final int requestCode;
    private final ViewGroup bar;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService writing = Executors.newSingleThreadExecutor();

    private Network network;
    private Job job;
    private int shownPercent;

    FileSaver(Activity activity, int requestCode, ViewGroup bar) {
        this.activity = activity;
        this.requestCode = requestCode;
        this.bar = bar;
    }

    void use(Network network) {
        this.network = network;
    }

    void stop() {
        if (job != null) {
            job.cancelled = true;
        }
        writing.shutdown();
    }

    /** A page asked to save something: a file on the box, or one the page made itself. */
    void save(WebView page, String url, String agent, String disposition, String type) {
        if (job != null) {
            toast(activity.getString(R.string.busy_saving));
            return;
        }
        Uri address = Uri.parse(url);
        String scheme = address.getScheme();
        if ("blob".equalsIgnoreCase(scheme) || "data".equalsIgnoreCase(scheme)) {
            page.evaluateJavascript(
                    "window.__fayaSpotFiles ? __fayaSpotFiles.hold(" + quoted(url) + ") : ''",
                    given -> choosePlace(new Job(url, agent, fullName(unquoted(given), disposition, null, type),
                            typeOf(type), page)));
        } else if (Box.isBoxPage(scheme, address.getHost())) {
            choosePlace(new Job(url, agent, fullName(null, disposition, address.getEncodedPath(), type),
                    typeOf(type), null));
        } else {
            toast(activity.getString(R.string.no_app_for_link));
        }
    }

    private void choosePlace(Job next) {
        if (job != null) {
            return;
        }
        job = next;
        Intent choose = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(next.type)
                .putExtra(Intent.EXTRA_TITLE, next.name);
        try {
            activity.startActivityForResult(choose, requestCode);
        } catch (ActivityNotFoundException e) {
            job = null;
            toast(activity.getString(R.string.no_app_for_files));
        }
    }

    /** The person chose a place, or changed their mind. */
    void onPlaceChosen(int result, Intent data) {
        Uri place = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        Job chosen = job;
        if (place == null) {
            job = null;
            return;
        }
        if (chosen == null) {
            // Android closed the app while the person was choosing, so what to save is forgotten.
            delete(place);
            toast(activity.getString(R.string.not_saved, activity.getString(R.string.app_name)));
            return;
        }
        chosen.place = place;
        shownPercent = -1;
        show(activity.getString(R.string.saving, chosen.name), null, R.string.cancel, () -> chosen.cancelled = true);
        if (chosen.page != null) {
            saveFromPage(chosen);
        } else {
            Network from = network;
            writing.execute(() -> saveFromBox(chosen, from));
        }
    }

    // Files on the box.

    private void saveFromBox(Job job, Network from) {
        boolean saved = false;
        try {
            saved = copy(job, from);
        } catch (IOException | RuntimeException e) {
            // Said below. RuntimeException too: places to save files are other apps, and throw all kinds.
        }
        finish(job, saved);
    }

    private boolean copy(Job job, Network from) throws IOException {
        if (from == null) {
            return false;
        }
        HttpURLConnection connection = open(job, from);
        try (InputStream in = connection.getInputStream();
                OutputStream out = activity.getContentResolver().openOutputStream(job.place, "w")) {
            if (out == null) {
                return false;
            }
            long size = connection.getContentLengthLong();
            long done = 0;
            byte[] part = new byte[64 * 1024];
            int count;
            while ((count = in.read(part)) != -1) {
                if (job.cancelled) {
                    return false;
                }
                out.write(part, 0, count);
                done += count;
                progress(job, done, size);
            }
            // The connection says so itself when a file is cut short.
            return true;
        } finally {
            connection.disconnect();
        }
    }

    /** Follows the box's own redirects, with each address's own cookies, and never leaves the box. */
    private static HttpURLConnection open(Job job, Network from) throws IOException {
        URL url = new URL(job.url);
        for (int i = 0; i <= MOST_REDIRECTS; i++) {
            if (!Box.isBoxPage(url.getProtocol(), url.getHost())) {
                throw new IOException("Not on the box");
            }
            HttpURLConnection connection = (HttpURLConnection) from.openConnection(url);
            connection.setConnectTimeout(CONNECT_MS);
            connection.setReadTimeout(READ_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", job.agent);
            // Otherwise Android asks for gzip, and then can't say how big the file is.
            connection.setRequestProperty("Accept-Encoding", "identity");
            String cookies = CookieManager.getInstance().getCookie(url.toString());
            if (cookies != null) {
                connection.setRequestProperty("Cookie", cookies);
            }
            int status = connection.getResponseCode();
            if (status == 200) {
                return connection;
            }
            String next = connection.getHeaderField("Location");
            connection.disconnect();
            if (status < 300 || status >= 400 || next == null) {
                throw new IOException("The box answered " + status);
            }
            url = new URL(url, next);
        }
        throw new IOException("Too many redirects");
    }

    // Files a page made. assets/page.js sends them in parts, each when it's asked for the next.

    private void saveFromPage(Job job) {
        OutputStream out = openForWriting(job.place);
        String address = job.page.getUrl();
        if (out == null || address == null) {
            close(out);
            finish(job, false);
            return;
        }
        Uri page = Uri.parse(address);
        Uri origin = Uri.parse(page.getScheme() + "://" + page.getEncodedAuthority());
        String token = UUID.randomUUID().toString();
        WebMessagePort[] ports = job.page.createWebMessageChannel();
        job.port = ports[0];
        job.port.setWebMessageCallback(new PageReader(job, out));
        job.page.evaluateJavascript(
                "window.__fayaSpotFiles ? (__fayaSpotFiles.send(" + quoted(token) + "), 1) : 0",
                answer -> {
                    if ("1".equals(answer)) {
                        job.page.postWebMessage(new WebMessage(token, new WebMessagePort[] {ports[1]}), origin);
                    } else {
                        // The page was left while the person was choosing.
                        job.port.close();
                        close(out);
                        finish(job, false);
                    }
                });
    }

    private final class PageReader extends WebMessagePort.WebMessageCallback {
        private final Job job;
        private final OutputStream out;
        private long size;
        private long done;
        private boolean over;

        PageReader(Job job, OutputStream out) {
            this.job = job;
            this.out = out;
        }

        @Override
        public void onMessage(WebMessagePort port, WebMessage message) {
            String text = message.getData();
            if (over || text == null) {
                return;
            }
            if (job.cancelled || text.equals("failed")) {
                end(port, false);
            } else if (text.equals("end")) {
                end(port, true);
            } else if (text.startsWith("size:")) {
                size = Long.parseLong(text.substring(5));
                port.postMessage(new WebMessage("next"));
            } else if (text.startsWith("part:")) {
                writing.execute(() -> {
                    boolean written = write(text.substring(5));
                    main.post(() -> {
                        if (written) {
                            port.postMessage(new WebMessage("next"));
                        } else {
                            end(port, false);
                        }
                    });
                });
            }
        }

        private boolean write(String base64) {
            try {
                byte[] part = Base64.decode(base64, Base64.DEFAULT);
                out.write(part);
                done += part.length;
                progress(job, done, size);
                return true;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        }

        private void end(WebMessagePort port, boolean whole) {
            over = true;
            port.close();
            writing.execute(() -> finish(job, close(out) && whole && done == size));
        }
    }

    // What the person sees.

    private void progress(Job job, long done, long size) {
        if (size <= 0) {
            return;
        }
        int percent = (int) (done * 100 / size);
        main.post(() -> {
            // Every tenth, so that a screen reader isn't talking all the time.
            if (this.job == job && percent / 10 != shownPercent / 10) {
                shownPercent = percent;
                TextView text = bar.findViewById(R.id.saving_text);
                if (text != null) {
                    text.setText(activity.getString(R.string.saving_percent, job.name, percent));
                }
            }
        });
    }

    private void finish(Job done, boolean saved) {
        if (!saved) {
            delete(done.place);
        }
        main.post(() -> {
            job = null;
            if (activity.isDestroyed()) {
                return;
            }
            if (saved) {
                show(activity.getString(R.string.saved, done.name), () -> open(done), R.string.close, this::hide);
            } else if (done.cancelled) {
                hide();
            } else {
                show(activity.getString(R.string.not_saved, done.name), null, R.string.close, this::hide);
            }
        });
    }

    private void open(Job done) {
        Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(done.place, activity.getContentResolver().getType(done.place))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(view);
            hide();
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(activity.getString(R.string.no_app_for_link));
        }
    }

    private void show(String words, Runnable open, int closeWord, Runnable close) {
        if (bar.getChildCount() == 0) {
            activity.getLayoutInflater().inflate(R.layout.saving, bar);
        }
        bar.setVisibility(View.VISIBLE);
        ((TextView) bar.findViewById(R.id.saving_text)).setText(words);
        View openButton = bar.findViewById(R.id.saving_open);
        openButton.setVisibility(open == null ? View.GONE : View.VISIBLE);
        openButton.setOnClickListener(open == null ? null : view -> open.run());
        Button closeButton = bar.findViewById(R.id.saving_close);
        closeButton.setText(closeWord);
        closeButton.setOnClickListener(view -> close.run());
    }

    private void hide() {
        bar.setVisibility(View.GONE);
    }

    private void toast(String words) {
        Toast.makeText(activity, words, Toast.LENGTH_LONG).show();
    }

    // Small helpers.

    private String fullName(String given, String disposition, String path, String type) {
        String name = FileNames.choose(given, disposition, path);
        if (name == null) {
            name = activity.getString(R.string.app_name);
        }
        String ending = MimeTypeMap.getSingleton().getExtensionFromMimeType(typeOf(type));
        return name.indexOf('.') < 0 && ending != null ? name + "." + ending : name;
    }

    private static String typeOf(String type) {
        if (type == null || type.isEmpty()) {
            return UNKNOWN_TYPE;
        }
        int more = type.indexOf(';');
        return (more < 0 ? type : type.substring(0, more)).trim();
    }

    /** A JavaScript string. */
    private static String quoted(String text) {
        return org.json.JSONObject.quote(text);
    }

    /** What evaluateJavascript gives back for a string, or null for anything else. */
    private static String unquoted(String json) {
        try {
            Object value = new org.json.JSONTokener(json).nextValue();
            return value instanceof String ? (String) value : null;
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    private OutputStream openForWriting(Uri place) {
        try {
            return activity.getContentResolver().openOutputStream(place, "w");
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean close(OutputStream out) {
        if (out == null) {
            return false;
        }
        try {
            out.close();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Takes out a file that's empty or cut short. */
    private void delete(Uri place) {
        ContentResolver files = activity.getContentResolver();
        try {
            DocumentsContract.deleteDocument(files, place);
        } catch (Exception e) {
            // Some places don't allow it. An empty file is left behind.
        }
    }
}
