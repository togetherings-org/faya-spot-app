package spot.faya.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.net.Network;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;

/** The app's one screen: the box's pages, or what to do to get to them. */
public final class MainActivity extends Activity implements BoxFinder.Listener {

    private static final int CHOOSE_FILES = 1;
    private static final int SAVE_FILE = 2;
    private static final String SAVED_PAGE = "page";
    /** A Wi-Fi can drop out for a moment, so wait a little before saying that it's gone. */
    private static final int LOST_AFTER_MS = 2500;

    private enum Screen { LOOKING, NO_WIFI, JOINING, NOT_JOINED, NOT_A_BOX, LOST, PAGE_FAILED, PAGES }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable sayLost = this::onNoWifi;

    private BoxFinder finder;
    private FileSaver saver;
    private ViewGroup root;
    private ViewGroup pages;
    private ViewGroup statusPlace;
    private WebView web;
    private String pageScript;

    private Screen screen;
    private BoxFinder.Hint hint = BoxFinder.Hint.NONE;
    /** The box's address in use, once one is found. */
    private String address;
    /** The page to open once the box is found again. */
    private String wanted;
    private boolean pageFailed;
    /** Whether pages may load nothing, because the app doesn't know that it's on a box's Wi-Fi. */
    private boolean held = true;

    private View fullScreen;
    private WebChromeClient.CustomViewCallback fullScreenOver;
    private ValueCallback<Uri[]> chosenFiles;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        root = findViewById(R.id.root);
        pages = findViewById(R.id.pages);
        statusPlace = findViewById(R.id.status_place);
        saver = new FileSaver(this, SAVE_FILE, findViewById(R.id.saving_place));
        pageScript = readPageScript();
        wanted = state == null ? null : state.getString(SAVED_PAGE);
        keepClearOfSystemBars();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        finder = new BoxFinder(this, this);
        finder.start();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        String page = web == null ? wanted : web.getUrl();
        if (page != null) {
            state.putString(SAVED_PAGE, page);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
        }
        // People come back here from the Wi-Fi settings, perhaps with something put right.
        if (screen == Screen.NOT_A_BOX) {
            finder.look();
        }
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        finder.stop();
        saver.stop();
        closePages();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration changed) {
        super.onConfigurationChanged(changed);
        // The light or dark colors may be different now.
        root.setBackgroundColor(getColor(R.color.page));
        styleSystemBars();
        if (screen != null && screen != Screen.PAGES) {
            show(screen);
        }
    }

    // What BoxFinder found.

    @Override
    public void onNoWifi() {
        show(web == null ? Screen.NO_WIFI : Screen.LOST);
    }

    @Override
    public void onLooking() {
        holdPages(true);
        // With a page open already, it stays while the app looks again.
        if (screen != Screen.PAGES) {
            show(Screen.LOOKING);
        }
    }

    @Override
    public void onNotABox(BoxFinder.Hint hint) {
        main.removeCallbacks(sayLost);
        this.hint = hint;
        show(Screen.NOT_A_BOX);
    }

    @Override
    public void onLost() {
        // The app stays bound to the Wi-Fi that's gone. If it didn't, a page could send its next request, with what
        // someone typed, over mobile data to the public faya.spot.
        holdPages(true);
        main.postDelayed(sayLost, LOST_AFTER_MS);
    }

    @Override
    public void onJoining() {
        main.removeCallbacks(sayLost);
        holdPages(true);
        show(Screen.JOINING);
    }

    @Override
    public void onNotJoined() {
        show(Screen.NOT_JOINED);
    }

    @Override
    public void onFound(Network network, String found) {
        main.removeCallbacks(sayLost);
        holdPages(false);
        saver.use(network);
        boolean moved = address != null && !address.equals(found);
        address = found;
        if (web == null) {
            openPages(wanted != null && isOnBox(Uri.parse(wanted)) ? wanted : Box.homePage(found));
        } else if (moved) {
            open(Box.homePage(found));
        } else if (pageFailed) {
            open(web.getUrl() == null ? Box.homePage(found) : web.getUrl());
        } else {
            show(Screen.PAGES);
        }
    }

    // The box's pages.

    /** The box's apps need JavaScript, and only a box's pages open here. */
    @SuppressLint("SetJavaScriptEnabled")
    private void openPages(String page) {
        web = new WebView(this);
        pages.addView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        web.setWebViewClient(new Pages());
        web.setWebChromeClient(new PageRequests());
        web.setDownloadListener((url, agent, disposition, type, size) ->
                saver.save(web, url, agent, disposition, type));
        // Pages ask whether the phone is online. For the box's pages, being on its Wi-Fi is.
        web.setNetworkAvailable(true);
        open(page);
    }

    private void open(String page) {
        pageFailed = false;
        if (screen != Screen.PAGES) {
            show(Screen.LOOKING);
        }
        web.loadUrl(page);
    }

    /** Pages load nothing, not even by themselves, unless the app knows that it's on a box's Wi-Fi. */
    private void holdPages(boolean hold) {
        held = hold;
        if (web != null) {
            web.getSettings().setBlockNetworkLoads(hold);
        }
    }

    private void closePages() {
        if (web != null) {
            leaveFullScreen();
            pages.removeView(web);
            web.destroy();
            web = null;
        }
    }

    private boolean isOnBox(Uri page) {
        return Box.isBoxPage(page.getScheme(), page.getHost());
    }

    private final class Pages extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri link = request.getUrl();
            if (isOnBox(link) || !request.isForMainFrame()) {
                return false;
            }
            openOutside(link);
            return true;
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            view.evaluateJavascript(pageScript, null);
            if (!pageFailed) {
                show(Screen.PAGES);
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            view.evaluateJavascript(pageScript, null);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                pageFailed = true;
                show(finder.hasWifi() ? Screen.PAGE_FAILED : Screen.LOST);
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Android closes a page to free memory, which phones with little of it do often. Open it again,
            // now or once there's a box (onFound).
            String page = view.getUrl();
            closePages();
            wanted = page == null ? Box.homePage(address) : page;
            if (!held) {
                openPages(wanted);
            }
            return true;
        }
    }

    private void openOutside(Uri link) {
        if ("intent".equalsIgnoreCase(link.getScheme())) {
            openInNamedApp(link);
            return;
        }
        if (!Box.isOutsideLink(link.getScheme())) {
            toast(R.string.no_app_for_link);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, link).addCategory(Intent.CATEGORY_BROWSABLE));
            if (link.getScheme().startsWith("http")) {
                toast(R.string.opens_in_browser);
            }
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_app_for_link);
        }
    }

    /**
     * Android's own kind of link (intent://), which says which app opens an address, such as F-Droid on a box's app store.
     * Only the address and the app are taken from it, as if someone had shared the link with that app. The rest could reach
     * parts of apps that pages have no business with.
     */
    private void openInNamedApp(Uri link) {
        try {
            Intent asked = Intent.parseUri(link.toString(), Intent.URI_INTENT_SCHEME);
            Uri address = asked.getData();
            String app = asked.getPackage();
            if (address == null || app == null || app.equals(getPackageName()) || !Box.isOutsideLink(address.getScheme())) {
                toast(R.string.no_app_for_link);
                return;
            }
            startActivity(new Intent(Intent.ACTION_VIEW, address).setPackage(app).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (URISyntaxException | ActivityNotFoundException | SecurityException e) {
            toast(R.string.no_app_for_link);
        }
    }

    /** In the phone's browser, since the app only reaches the box, which has no copy. */
    private void openPrivacyPolicy() {
        if (finder.browserHasInternet(held ? null : address)) {
            openOutside(Uri.parse(Box.PRIVACY_POLICY));
        } else {
            toast(R.string.privacy_needs_internet);
        }
    }

    /** What pages ask the browser for: choosing files, and showing a video on the whole screen. */
    private final class PageRequests extends WebChromeClient {

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> answer, FileChooserParams wanted) {
            answerFiles(null);
            chosenFiles = answer;
            try {
                startActivityForResult(wanted.createIntent(), CHOOSE_FILES);
            } catch (ActivityNotFoundException e) {
                answerFiles(null);
                toast(R.string.no_app_for_files);
            }
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback over) {
            leaveFullScreen();
            fullScreen = view;
            fullScreenOver = over;
            ViewGroup window = (ViewGroup) getWindow().getDecorView();
            window.addView(view, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            showSystemBars(false);
        }

        @Override
        public void onHideCustomView() {
            leaveFullScreen();
        }
    }

    private void answerFiles(Uri[] files) {
        if (chosenFiles != null) {
            chosenFiles.onReceiveValue(files);
            chosenFiles = null;
        }
    }

    private void leaveFullScreen() {
        if (fullScreen == null) {
            return;
        }
        ((ViewGroup) getWindow().getDecorView()).removeView(fullScreen);
        fullScreen = null;
        fullScreenOver.onCustomViewHidden();
        fullScreenOver = null;
        showSystemBars(true);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == CHOOSE_FILES) {
            answerFiles(result == RESULT_OK ? filesIn(data) : null);
        } else if (request == SAVE_FILE) {
            saver.onPlaceChosen(result, data);
        }
    }

    private static Uri[] filesIn(Intent data) {
        if (data == null) {
            return null;
        }
        ClipData several = data.getClipData();
        if (several != null && several.getItemCount() > 0) {
            Uri[] files = new Uri[several.getItemCount()];
            for (int i = 0; i < files.length; i++) {
                files[i] = several.getItemAt(i).getUri();
            }
            return files;
        }
        return data.getData() == null ? null : new Uri[] {data.getData()};
    }

    // Going back: out of a video, then to the page before, then out of the app, which keeps its place.

    private void goBack() {
        if (fullScreen != null) {
            leaveFullScreen();
        } else if (web != null && screen == Screen.PAGE_FAILED && web.canGoBack()) {
            pageFailed = false;
            web.goBack();
        } else if (web != null && screen == Screen.PAGES && web.canGoBack()) {
            web.goBack();
        } else {
            moveTaskToBack(true);
        }
    }

    /** Android 12 and earlier. Newer ones call goBack() through the dispatcher in onCreate. */
    @Override
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        goBack();
    }

    // The screen that shows until the pages do.

    private void show(Screen next) {
        screen = next;
        pages.setVisibility(next == Screen.PAGES ? View.VISIBLE : View.INVISIBLE);
        statusPlace.setVisibility(next == Screen.PAGES ? View.GONE : View.VISIBLE);
        statusPlace.removeAllViews();
        if (next == Screen.PAGES) {
            return;
        }
        getLayoutInflater().inflate(R.layout.status, statusPlace);
        button(R.id.status_privacy, R.string.privacy_policy, this::openPrivacyPolicy);
        findViewById(R.id.status_progress).setVisibility(
                next == Screen.LOOKING || next == Screen.JOINING ? View.VISIBLE : View.GONE);
        button(R.id.status_main, 0, null);
        button(R.id.status_other, 0, null);
        button(R.id.status_last, 0, null);
        switch (next) {
            case LOOKING:
                words(R.string.looking_title, R.string.looking_words, 0);
                break;
            case NO_WIFI:
                words(R.string.no_wifi_title, R.string.no_wifi_words, R.string.no_wifi_more);
                waysToJoin();
                break;
            case JOINING:
                words(R.string.joining_title, R.string.joining_words, 0);
                button(R.id.status_other, R.string.cancel, finder::cancelJoin);
                break;
            case NOT_JOINED:
                words(R.string.not_joined_title, R.string.not_joined_words, 0);
                waysToJoin();
                break;
            case NOT_A_BOX:
                words(R.string.not_a_box_title, R.string.not_a_box_words, hintWords());
                waysToJoin();
                button(R.id.status_last, R.string.try_again, finder::look);
                break;
            case LOST:
                words(R.string.lost_title, R.string.lost_words, R.string.no_wifi_more);
                waysToJoin();
                break;
            default:
                words(R.string.page_failed_title, R.string.page_failed_words, 0);
                button(R.id.status_main, R.string.try_again, finder::look);
                button(R.id.status_other, R.string.go_home, () -> open(Box.homePage(address)));
                break;
        }
    }

    private int hintWords() {
        switch (hint) {
            case VPN:
                return R.string.hint_vpn;
            case PRIVATE_DNS:
                return R.string.hint_private_dns;
            default:
                return 0;
        }
    }

    private void words(int title, int words, int more) {
        ((TextView) findViewById(R.id.status_title)).setText(title);
        ((TextView) findViewById(R.id.status_words)).setText(words);
        TextView last = findViewById(R.id.status_more);
        last.setVisibility(more == 0 ? View.GONE : View.VISIBLE);
        if (more != 0) {
            last.setText(more);
        }
    }

    private void button(int id, int words, Runnable press) {
        Button button = findViewById(id);
        button.setVisibility(words == 0 ? View.GONE : View.VISIBLE);
        if (words != 0) {
            button.setText(words);
            button.setOnClickListener(view -> press.run());
        }
    }

    /** Connect, where the app can do that itself, and the phone's Wi-Fi settings, which also have other boxes' Wi-Fi. */
    private void waysToJoin() {
        if (finder.canJoin()) {
            button(R.id.status_main, R.string.connect, this::connect);
            button(R.id.status_other, R.string.open_wifi, this::openWifiSettings);
        } else {
            button(R.id.status_main, R.string.open_wifi, this::openWifiSettings);
        }
    }

    private void connect() {
        if (finder.wifiIsOn()) {
            finder.join(getString(R.string.wifi_name));
        } else {
            toast(R.string.wifi_is_off);
            openWifiSettings();
        }
    }

    private void openWifiSettings() {
        // Android 10 and later show the list of networks over the app, so people stay where they are.
        String settings = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS;
        try {
            startActivity(new Intent(settings));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void toast(int words) {
        Toast.makeText(this, words, Toast.LENGTH_LONG).show();
    }

    // The phone's own bars. From Android 15, apps draw behind them unless they keep clear.

    private void keepClearOfSystemBars() {
        styleSystemBars();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    /** Dark icons on a light screen, from Android 15, where the bars show the app's own color. */
    private void styleSystemBars() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return;
        }
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars == null) {
            return;
        }
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        bars.setSystemBarsAppearance(dark ? 0 : light, light);
    }

    @SuppressWarnings("deprecation")
    private void showSystemBars(boolean show) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) {
                return;
            }
            if (show) {
                bars.show(WindowInsets.Type.systemBars());
            } else {
                bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                bars.hide(WindowInsets.Type.systemBars());
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(show ? View.SYSTEM_UI_FLAG_VISIBLE
                    : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private String readPageScript() {
        try (InputStream in = getAssets().open("page.js")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            int count;
            while ((count = in.read(part)) != -1) {
                out.write(part, 0, count);
            }
            return out.toString("UTF-8");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
