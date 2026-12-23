package com.nazzilhaplus.app;

import android.Manifest;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import android.widget.FrameLayout;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.QueryPurchasesParams;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity implements PurchasesUpdatedListener {

    private static final String TAG = "NazzilhaPlus";
    private static final String API_BASE = "https://www.vip-dl.com";
    private static final String SITE_URL = "https://www.vip-dl.com";
    private static final int FREE_DAILY_LIMIT = 3;
    private static final int STORAGE_PERM_CODE = 100;
    private static final int MAX_HISTORY = 10;
    private static final String SUBSCRIPTION_ID = "premium_monthly";

    // ── Billing ──────────────────────────────────────────────────────────────
    private BillingClient billingClient;

    // ── Views ────────────────────────────────────────────────────────────────
    private EditText urlInput;
    private Button pasteBtn, fetchBtn;
    private LinearLayout premiumBtn;
    private TextView premiumBtnTitle, premiumBtnSub;
    private ImageButton langBtn;
    private ImageButton menuBtn;
    private ProgressBar loadingSpinner;
    private TextView errorBox;
    private LinearLayout resultCard, formatsContainer, progressSection, hintCard;
    private LinearLayout historySection, historyList;
    private ImageView thumbnail;
    private TextView platformBadge, videoTitle, progressPercent, downloadFilename;
    private ProgressBar downloadProgress;
    private TextView footerHowTo, footerPrivacy, footerAbout;
    private Button clearHistoryBtn;
    private LinearLayout rootLayout, headerBar, heroSection, statsBar;
    private LinearLayout urlInputCard, urlInputField, footerSection;
    private LinearLayout occasionBanner;
    private TextView occasionBannerText;

    // ── Download state ───────────────────────────────────────────────────────
    private String pendingDlUrl;
    private String pendingDlFilename;
    private String pendingPlatform = "Other";
    private boolean downloadPending = false;

    private static final List<String> VIDEO_DOMAINS = Arrays.asList(
        "tiktok.com", "vm.tiktok.com", "vt.tiktok.com",
        "instagram.com", "instagr.am",
        "facebook.com", "fb.watch",
        "pinterest.com", "pin.it",
        "twitter.com", "x.com",
        "snapchat.com",
        "dailymotion.com", "vimeo.com", "bilibili.com",
        "twitch.tv", "reddit.com"
    );

    // ══════════════════════════════════════════════════════════════════════════
    //  Lifecycle
    // ══════════════════════════════════════════════════════════════════════════

    @Override
    protected void attachBaseContext(android.content.Context base) {
        String lang = base.getSharedPreferences("nazzilha_prefs", MODE_PRIVATE)
                .getString("app_lang", "");
        if (!lang.isEmpty()) {
            java.util.Locale locale = new java.util.Locale(lang);
            java.util.Locale.setDefault(locale);
            android.content.res.Configuration config = new android.content.res.Configuration();
            config.setLocale(locale);
            base = base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }

    private void toggleLanguage() {
        String current = getPrefs().getString("app_lang", "");
        String next = "ar".equals(current) ? "en" : "ar";
        getPrefs().edit().putString("app_lang", next).apply();
        recreate();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        applyAppTheme();
        setupListeners();
        showDisclaimerIfNeeded();
        NotificationReceiver.createChannel(this);
        requestNotificationPermission();
        NotificationReceiver.schedule(this);

        setupBilling();
        fetchOccasion();

        FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> {
            if (token != null)
                getPrefs().edit().putString("fcm_token", token).apply();
        });

        refreshHistory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        autoFillClipboard();
        sendSessionPing();
        if (billingClient != null && billingClient.isReady()) {
            checkExistingSubscription();
        }
        // Resume ZainCash polling if user just returned from browser
        String savedOrderId = getPrefs().getString("zc_order_id", "");
        if (!savedOrderId.isEmpty() && !isPremiumActive()) {
            pendingZcOrderId = savedOrderId;
            startZainCashPolling(savedOrderId);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  View binding
    // ══════════════════════════════════════════════════════════════════════════

    private void bindViews() {
        urlInput         = findViewById(R.id.urlInput);
        pasteBtn         = findViewById(R.id.pasteBtn);
        fetchBtn         = findViewById(R.id.fetchBtn);
        menuBtn          = findViewById(R.id.menuBtn);
        premiumBtn       = findViewById(R.id.premiumBtn);
        premiumBtnTitle  = findViewById(R.id.premiumBtnTitle);
        premiumBtnSub    = findViewById(R.id.premiumBtnSub);
        langBtn          = findViewById(R.id.langBtn);
        loadingSpinner   = findViewById(R.id.loadingSpinner);
        errorBox         = findViewById(R.id.errorBox);
        resultCard       = findViewById(R.id.resultCard);
        formatsContainer = findViewById(R.id.formatsContainer);
        progressSection  = findViewById(R.id.progressSection);
        hintCard         = findViewById(R.id.hintCard);
        historySection   = findViewById(R.id.historySection);
        historyList      = findViewById(R.id.historyList);
        clearHistoryBtn  = findViewById(R.id.clearHistoryBtn);
        thumbnail        = findViewById(R.id.thumbnail);
        platformBadge    = findViewById(R.id.platformBadge);
        videoTitle       = findViewById(R.id.videoTitle);
        progressPercent  = findViewById(R.id.progressPercent);
        downloadFilename = findViewById(R.id.downloadFilename);
        downloadProgress = findViewById(R.id.downloadProgress);
        footerHowTo      = findViewById(R.id.footerHowTo);
        footerPrivacy    = findViewById(R.id.footerPrivacy);
        footerAbout      = findViewById(R.id.footerAbout);
        rootLayout       = findViewById(R.id.rootLayout);
        headerBar        = findViewById(R.id.headerBar);
        heroSection      = findViewById(R.id.heroSection);
        statsBar         = findViewById(R.id.statsBar);
        urlInputCard     = findViewById(R.id.urlInputCard);
        urlInputField    = findViewById(R.id.urlInputField);
        footerSection    = findViewById(R.id.footerSection);
        occasionBanner   = findViewById(R.id.occasionBanner);
        occasionBannerText = findViewById(R.id.occasionBannerText);
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Listeners
    // ══════════════════════════════════════════════════════════════════════════

    private void setupListeners() {
        pasteBtn.setOnClickListener(v -> {
            String clip = getClipboardText();
            if (!clip.isEmpty()) {
                urlInput.setText(clip);
                urlInput.setSelection(clip.length());
            } else {
                Toast.makeText(this, "الحافظة فارغة", Toast.LENGTH_SHORT).show();
            }
        });

        fetchBtn.setOnClickListener(v -> fetchInfo());

        langBtn.setOnClickListener(v -> toggleLanguage());
        menuBtn.setOnClickListener(v -> showPopupMenu(v));
        premiumBtn.setOnClickListener(v -> {
            if (isPremiumActive()) {
                Toast.makeText(this, "✅ اشتراكك نشط", Toast.LENGTH_SHORT).show();
            } else {
                launchBillingFlow();
            }
        });
        refreshPremiumButton();

        clearHistoryBtn.setOnClickListener(v -> {
            getPrefs().edit().remove("dl_history").apply();
            refreshHistory();
        });

        footerHowTo.setOnClickListener(v -> showHowToDialog());
        footerPrivacy.setOnClickListener(v -> showPrivacyDialog());
        footerAbout.setOnClickListener(v -> showAboutDialog());
    }

    private void showPopupMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        MenuInflater inflater = popup.getMenuInflater();
        inflater.inflate(R.menu.main_menu, popup.getMenu());

        // Show correct label for upgrade item based on premium status
        String premiumLabel = isPremiumActive()
                ? getString(R.string.menu_upgrade_active)
                : getString(R.string.menu_upgrade_inactive);
        popup.getMenu().findItem(R.id.menu_upgrade).setTitle(premiumLabel);

        // Show correct bubble label based on running state
        boolean bubbleRunning = BubbleService.isRunning(this);
        popup.getMenu().findItem(R.id.menu_bubble).setTitle(
                bubbleRunning ? getString(R.string.menu_item_bubble_on)
                              : getString(R.string.menu_item_bubble_off));

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_upgrade) {
                if (isPremiumActive()) Toast.makeText(this, getString(R.string.premium_active_toast), Toast.LENGTH_SHORT).show();
                else launchBillingFlow();
                return true;
            }
            if (id == R.id.menu_bubble)   { toggleBubble();        return true; }
            if (id == R.id.menu_theme)    { showThemePicker();     return true; }
            if (id == R.id.menu_how_to)   { showHowToDialog();     return true; }
            if (id == R.id.menu_privacy)  { showPrivacyDialog();   return true; }
            if (id == R.id.menu_about)    { showAboutDialog();     return true; }
            if (id == R.id.menu_blog)     { openUrl(SITE_URL);     return true; }
            if (id == R.id.menu_contact)  { openEmail();           return true; }
            return false;
        });
        popup.show();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Floating Bubble
    // ══════════════════════════════════════════════════════════════════════════

    private static final int REQ_OVERLAY = 5001;

    private void toggleBubble() {
        if (BubbleService.isRunning(this)) {
            BubbleService.stop(this);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQ_OVERLAY);
        } else {
            BubbleService.start(this);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
                BubbleService.start(this);
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Theme system
    // ══════════════════════════════════════════════════════════════════════════

    private AppTheme currentTheme() {
        return AppTheme.fromId(getPrefs().getString(AppTheme.PREF_KEY, "purple"));
    }

    private void applyAppTheme() {
        AppTheme t = currentTheme();

        // Window colors
        getWindow().setStatusBarColor(t.headerColor);
        getWindow().setNavigationBarColor(t.bgColor);

        // Structural backgrounds
        if (rootLayout   != null) rootLayout.setBackgroundColor(t.bgColor);
        if (headerBar    != null) headerBar.setBackgroundColor(t.headerColor);
        if (heroSection  != null) {
            GradientDrawable hero = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{t.heroStartColor, t.heroEndColor});
            heroSection.setBackground(hero);
        }
        if (statsBar     != null) statsBar.setBackground(makeCard(t.cardBgColor, 16));
        if (urlInputCard != null) urlInputCard.setBackground(makeCard(t.cardBgColor, 16));
        if (urlInputField!= null) {
            GradientDrawable inputBg = new GradientDrawable();
            inputBg.setColor(t.inputBgColor);
            inputBg.setCornerRadius((float) dp(12));
            inputBg.setStroke(dp(1), t.inputBorderColor);
            urlInputField.setBackground(inputBg);
        }
        if (resultCard   != null) resultCard.setBackground(makeCard(t.cardBgColor, 16));
        if (progressSection != null) progressSection.setBackground(makeCard(t.cardBgColor, 16));
        if (historySection  != null) historySection.setBackground(makeCard(t.cardBgColor, 16));
        if (footerSection   != null) footerSection.setBackgroundColor(t.footerBgColor);

        // Fetch button
        if (fetchBtn != null) {
            GradientDrawable btn = new GradientDrawable();
            btn.setColor(t.accentColor);
            btn.setCornerRadius((float) dp(12));
            fetchBtn.setBackground(btn);
        }

        // Progress bar
        if (downloadProgress != null) {
            downloadProgress.setProgressTintList(ColorStateList.valueOf(t.accentColor));
            downloadProgress.setProgressBackgroundTintList(ColorStateList.valueOf(t.progressTrackColor));
        }
        if (progressPercent != null) progressPercent.setTextColor(t.accentColor);

        // Loading spinner
        if (loadingSpinner != null)
            loadingSpinner.setIndeterminateTintList(ColorStateList.valueOf(t.accentColor));

        // Platform badge chip
        if (platformBadge != null) {
            GradientDrawable chip = new GradientDrawable();
            chip.setColor(t.chipBgColor);
            chip.setCornerRadius((float) dp(24));
            chip.setStroke(dp(1), t.chipBorderColor);
            platformBadge.setBackground(chip);
            platformBadge.setTextColor(t.accentColor);
        }

        // Traverse all text views and remap colors
        if (rootLayout != null) applyTextTheme(rootLayout, t);
    }

    private void applyTextTheme(android.view.View v, AppTheme t) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            int c = tv.getCurrentTextColor();
            if (c == 0xFF1F1F2E || c == 0xFF374151) {
                tv.setTextColor(t.textPrimaryColor);
            } else if (c == 0xFF6B7280 || c == 0xFF9CA3AF) {
                tv.setTextColor(t.textSecondaryColor);
            } else if (c == 0xFF7C3AED || c == 0xFF6D28D9 || c == 0xFFA78BFA) {
                tv.setTextColor(t.accentColor);
            } else if (c == 0xFFC4B5FD) {
                tv.setTextColor(t.chipBorderColor);
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) applyTextTheme(vg.getChildAt(i), t);
        }
    }

    private GradientDrawable makeCard(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius((float) dp(radiusDp));
        return d;
    }

    private void showThemePicker() {
        String[] names = new String[AppTheme.ALL.length];
        for (int i = 0; i < AppTheme.ALL.length; i++) names[i] = AppTheme.ALL[i].name;

        String current = getPrefs().getString(AppTheme.PREF_KEY, "purple");
        int checked = 0;
        for (int i = 0; i < AppTheme.ALL.length; i++) {
            if (AppTheme.ALL[i].id.equals(current)) { checked = i; break; }
        }

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("🎨 اختر الثيم")
            .setSingleChoiceItems(names, checked, (dialog, which) -> {
                getPrefs().edit().putString(AppTheme.PREF_KEY, AppTheme.ALL[which].id).apply();
                dialog.dismiss();
                recreate();
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void showHowToDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.how_to_title))
            .setMessage(getString(R.string.how_to_message))
            .setPositiveButton(getString(R.string.dialog_got_it), null)
            .show();
    }

    private void showPrivacyDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.privacy_dialog_title))
            .setMessage(getString(R.string.privacy_message) + SITE_URL)
            .setPositiveButton(getString(R.string.dialog_ok), null)
            .setNeutralButton(getString(R.string.dialog_visit_site), (d, w) -> openUrl(SITE_URL))
            .show();
    }

    private void showAboutDialog() {
        String version = "2.0";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {}
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.about_title))
            .setMessage(String.format(getString(R.string.about_message), version)
                    + SITE_URL + getString(R.string.about_footer))
            .setPositiveButton(getString(R.string.dialog_ok), null)
            .setNeutralButton(getString(R.string.dialog_visit_site), (d, w) -> openUrl(SITE_URL))
            .show();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.open_url_error), Toast.LENGTH_SHORT).show();
        }
    }

    private void openEmail() {
        Intent intent = new Intent(Intent.ACTION_SENDTO,
                Uri.parse("mailto:ahmad.jassim1@hotmail.com"));
        intent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name));
        try {
            startActivity(Intent.createChooser(intent, null));
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.open_url_error), Toast.LENGTH_SHORT).show();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Clipboard
    // ══════════════════════════════════════════════════════════════════════════

    private String getClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
                return t != null ? t.toString().trim() : "";
            }
        } catch (Exception ignored) {}
        return "";
    }

    private boolean isVideoUrl(String url) {
        if (url == null || url.length() < 10) return false;
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false;
        String lower = url.toLowerCase();
        for (String d : VIDEO_DOMAINS) {
            if (lower.contains(d)) return true;
        }
        return false;
    }

    private void autoFillClipboard() {
        String clip = getClipboardText();
        String current = urlInput.getText().toString().trim();
        if (isVideoUrl(clip) && !clip.equals(current)) {
            urlInput.setText(clip);
            urlInput.setSelection(clip.length());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Disclaimer
    // ══════════════════════════════════════════════════════════════════════════

    private void showDisclaimerIfNeeded() {
        SharedPreferences p = getSharedPreferences("app_prefs", MODE_PRIVATE);
        if (p.getBoolean("disclaimer_accepted", false)) return;
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("سياسة الاستخدام")
            .setMessage(
                "هذا التطبيق مخصص للاستخدام الشخصي فقط.\n\n" +
                "يتحمل المستخدم المسؤولية الكاملة عن المحتوى الذي يحفظه، " +
                "ويجب التأكد من امتلاك الحقوق اللازمة.\n\n" +
                "باستخدامك هذا التطبيق فأنت توافق على سياسة الخصوصية وشروط الاستخدام."
            )
            .setPositiveButton("أوافق", (d, w) ->
                p.edit().putBoolean("disclaimer_accepted", true).apply())
            .setNeutralButton("سياسة الخصوصية", (d, w) -> openUrl(SITE_URL + "/privacy"))
            .setNegativeButton("رفض", (d, w) -> finishAffinity())
            .setCancelable(false)
            .show();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Fetch video info
    // ══════════════════════════════════════════════════════════════════════════

    private void fetchInfo() {
        String url = urlInput.getText().toString().trim();
        if (url.isEmpty()) {
            showError("أدخل رابطاً صحيحاً");
            return;
        }
        hideError();
        hideResult();
        setLoading(true);

        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection)
                    new URL(API_BASE + "/api/resolve").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Accept", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(30_000);
                conn.setReadTimeout(60_000);
                String body = "{\"url\":" + JSONObject.quote(url) + "}";
                conn.getOutputStream().write(body.getBytes("UTF-8"));

                int code = conn.getResponseCode();
                if (code == 429) {
                    runOnUiThread(() -> { setLoading(false); showError("طلبات كثيرة جداً — انتظر لحظة ثم حاول مجدداً"); });
                    conn.disconnect();
                    return;
                }
                if (code != 200) {
                    String errMsg = readErrorBody(conn);
                    runOnUiThread(() -> { setLoading(false); showError(errMsg); });
                    conn.disconnect();
                    return;
                }

                String respStr = readBody(conn.getInputStream());
                conn.disconnect();
                JSONObject resp = new JSONObject(respStr);

                if (resp.has("error")) {
                    String msg = resp.optString("error", "رابط غير مدعوم");
                    runOnUiThread(() -> { setLoading(false); showError(msg); });
                    return;
                }

                runOnUiThread(() -> { setLoading(false); displayResult(resp); });

            } catch (Exception e) {
                Log.e(TAG, "fetchInfo: " + e.getMessage());
                runOnUiThread(() -> {
                    setLoading(false);
                    showError("فشل الاتصال بالخادم — تأكد من الإنترنت");
                });
            }
        }).start();
    }

    private String readBody(InputStream is) throws Exception {
        byte[] buf = new byte[512 * 1024]; // 512KB max
        int totalRead = 0, n;
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        while ((n = is.read(buf)) != -1) {
            totalRead += n;
            if (totalRead > 512 * 1024) break;
            baos.write(buf, 0, n);
        }
        return baos.toString("utf-8");
    }

    private String readErrorBody(HttpURLConnection conn) {
        try {
            InputStream es = conn.getErrorStream();
            if (es != null) {
                JSONObject j = new JSONObject(readBody(es));
                String err = j.optString("error", "");
                if (!err.isEmpty()) return err;
            }
        } catch (Exception ignored) {}
        return "الرابط غير مدعوم أو الخادم غير متاح حالياً";
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Display result
    // ══════════════════════════════════════════════════════════════════════════

    private void displayResult(JSONObject data) {
        hintCard.setVisibility(View.GONE);

        String title    = data.optString("title", "بدون عنوان");
        String platform = data.optString("platform", "");
        String thumbUrl = data.optString("thumbnail", "");
        JSONArray fmts  = data.optJSONArray("formats");

        videoTitle.setText(title.isEmpty() ? "بدون عنوان" : title);
        platformBadge.setText(platform.isEmpty() ? "فيديو" : platform.toUpperCase());
        resultCard.setVisibility(View.VISIBLE);

        // Load thumbnail asynchronously
        if (!thumbUrl.isEmpty() && isSafeUrl(thumbUrl)) {
            final String tu = thumbUrl;
            new Thread(() -> {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(tu).openConnection();
                    c.setConnectTimeout(10_000);
                    c.setReadTimeout(10_000);
                    c.connect();
                    Bitmap bm = BitmapFactory.decodeStream(c.getInputStream());
                    c.disconnect();
                    if (bm != null) runOnUiThread(() -> thumbnail.setImageBitmap(bm));
                } catch (Exception ignored) {}
            }).start();
        }

        // Build format buttons
        formatsContainer.removeAllViews();
        if (fmts == null || fmts.length() == 0) {
            showError("لا توجد صيغ متاحة لهذا الرابط");
            resultCard.setVisibility(View.GONE);
            return;
        }

        for (int i = 0; i < fmts.length(); i++) {
            try {
                JSONObject fmt  = fmts.getJSONObject(i);
                String label    = fmt.optString("label", "تحميل");
                String dlUrl    = fmt.optString("url", "");
                String ext      = fmt.optString("ext", "mp4");
                String type     = fmt.optString("type", "video");
                if (dlUrl.isEmpty()) continue;

                String emoji    = "audio".equals(type) ? "🎵" : "image".equals(type) ? "🖼️" : "🎬";
                String filename = sanitizeFilename(title) + "." + ext;

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                AppTheme ct = currentTheme();
                GradientDrawable fmtBg = new GradientDrawable();
                fmtBg.setColor(ct.cardBgColor);
                fmtBg.setCornerRadius((float) dp(10));
                fmtBg.setStroke(dp(1), ct.dividerColor);
                row.setBackground(fmtBg);
                row.setPadding(dp(16), dp(12), dp(16), dp(12));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, dp(8));
                row.setLayoutParams(lp);
                row.setClickable(true);
                row.setFocusable(true);

                TextView emojiTv = new TextView(this);
                emojiTv.setText(emoji);
                emojiTv.setTextSize(18);
                emojiTv.setPadding(0, 0, dp(10), 0);

                TextView labelTv = new TextView(this);
                labelTv.setText(label);
                labelTv.setTextSize(14);
                labelTv.setTextColor(ct.textPrimaryColor);
                labelTv.setTypeface(labelTv.getTypeface(), android.graphics.Typeface.BOLD);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                labelTv.setLayoutParams(tlp);

                TextView extTv = new TextView(this);
                extTv.setText(ext.toUpperCase());
                extTv.setTextSize(11);
                extTv.setTextColor(ct.textSecondaryColor);

                row.addView(emojiTv);
                row.addView(labelTv);
                row.addView(extTv);

                final String finalUrl  = dlUrl;
                final String finalName = filename;
                final String finalTitle = title;
                final String finalPlatform = platform;
                row.setOnClickListener(v -> onFormatPicked(finalUrl, finalName, finalTitle, finalPlatform));

                formatsContainer.addView(row);
            } catch (Exception ignored) {}
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Format picked → quota check → ad → download
    // ══════════════════════════════════════════════════════════════════════════

    private void onFormatPicked(String dlUrl, String filename, String title, String platform) {
        pendingDlUrl      = dlUrl;
        pendingDlFilename = filename;
        pendingPlatform   = platform.isEmpty() ? "Other" : platform;
        downloadPending   = true;

        if (isPremiumActive() || canDownloadFree()) {
            saveHistory(title, platform);
            beginDownload();
        } else {
            showLimitDialog();
        }
    }

    // ── daily quota ──────────────────────────────────────────────────────────

    private boolean canDownloadFree() {
        String today = todayKey();
        SharedPreferences p = getPrefs();
        if (!today.equals(p.getString("dl_date", ""))) return true;
        return p.getInt("dl_count", 0) < FREE_DAILY_LIMIT;
    }

    private long millisUntilMidnight() {
        java.util.Calendar midnight = java.util.Calendar.getInstance();
        midnight.set(java.util.Calendar.HOUR_OF_DAY, 0);
        midnight.set(java.util.Calendar.MINUTE, 0);
        midnight.set(java.util.Calendar.SECOND, 0);
        midnight.set(java.util.Calendar.MILLISECOND, 0);
        midnight.add(java.util.Calendar.DAY_OF_MONTH, 1);
        return midnight.getTimeInMillis() - System.currentTimeMillis();
    }

    private String formatCountdown(long millis) {
        long h = millis / 3_600_000;
        long m = (millis % 3_600_000) / 60_000;
        long s = (millis % 60_000) / 1_000;
        if (h > 0) return String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s);
        return String.format(Locale.getDefault(), "%02d:%02d", m, s);
    }

    private String buildLimitMessageFromMillis(long millis) {
        return String.format(getString(R.string.limit_message), FREE_DAILY_LIMIT, formatCountdown(millis));
    }

    private void showLimitDialog() {
        long remaining = millisUntilMidnight();
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.limit_title))
            .setMessage(buildLimitMessageFromMillis(remaining))
            .setPositiveButton(getString(R.string.btn_premium), (d, w) -> launchBillingFlow())
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .create();
        dialog.show();

        android.widget.TextView msgView = dialog.findViewById(android.R.id.message);
        CountDownTimer timer = new CountDownTimer(remaining, 1000) {
            @Override public void onTick(long ms) {
                if (msgView != null) runOnUiThread(() ->
                    msgView.setText(buildLimitMessageFromMillis(ms)));
            }
            @Override public void onFinish() {
                if (dialog.isShowing()) dialog.dismiss();
            }
        }.start();
        dialog.setOnDismissListener(d -> timer.cancel());
    }

    // ── Premium (Wayl) ───────────────────────────────────────────────────────

    private void refreshPremiumButton() {
        if (isPremiumActive()) {
            premiumBtn.setBackgroundColor(android.graphics.Color.parseColor("#16A34A"));
            if (premiumBtnTitle != null) premiumBtnTitle.setText(getString(R.string.premium_active_label));
        } else {
            premiumBtn.setBackgroundColor(android.graphics.Color.parseColor("#F59E0B"));
            if (premiumBtnTitle != null) premiumBtnTitle.setText(getString(R.string.premium_btn_text));
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Google Play Billing
    // ══════════════════════════════════════════════════════════════════════════

    private void setupBilling() {
        billingClient = BillingClient.newBuilder(this)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .build();
        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult result) {
                if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    checkExistingSubscription();
                }
            }
            @Override
            public void onBillingServiceDisconnected() {}
        });
    }

    private void checkExistingSubscription() {
        QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.SUBS)
                .build();
        billingClient.queryPurchasesAsync(params, (result, purchases) -> {
            if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
            boolean active = false;
            for (Purchase p : purchases) {
                if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                    active = true;
                    acknowledgePurchase(p);
                }
            }
            boolean finalActive = active;
            runOnUiThread(() -> {
                if (finalActive) {
                    getPrefs().edit().putString("premium_expires", "2099-12-31 23:59").apply();
                    refreshPremiumButton();
                }
            });
        });
    }

    private void launchBillingFlow() {
        showPaymentDialog();
    }

    // ── ZainCash Payment ──────────────────────────────────────────────────────

    private String pendingZcOrderId = null;
    private android.os.Handler zcPollHandler = new android.os.Handler();
    private int zcPollCount = 0;
    private static final int ZC_MAX_POLLS = 24; // 2 min

    private void showPaymentDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("اشتراك Premium")
            .setMessage("ادفع 5,000 دينار شهرياً عبر ZainCash وحمّل بلا حدود")
            .setPositiveButton("ادفع عبر ZainCash", (d, w) -> showZainCashPhoneDialog())
            .setNeutralButton("أدخل كود تفعيل", (d, w) -> showRedeemCodeDialog())
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void showZainCashPhoneDialog() {
        android.widget.EditText phoneInput = new android.widget.EditText(this);
        phoneInput.setHint("07XXXXXXXX");
        phoneInput.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        int dp16 = (int)(16 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(dp16, dp16, dp16, 0);
        container.addView(phoneInput);

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("رقم هاتف ZainCash")
            .setView(container)
            .setPositiveButton("متابعة", (d, w) -> {
                String phone = phoneInput.getText().toString().trim();
                if (phone.length() < 10) {
                    Toast.makeText(this, "أدخل رقم هاتف صحيح", Toast.LENGTH_SHORT).show();
                    return;
                }
                initiateZainCash(phone);
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void initiateZainCash(String phone) {
        new Thread(() -> {
            try {
                org.json.JSONObject body = new org.json.JSONObject();
                body.put("phone", phone);
                java.net.URL url = new java.net.URL(API_BASE + "/api/zaincash/init");
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.getOutputStream().write(body.toString().getBytes("UTF-8"));
                int code = conn.getResponseCode();
                java.io.InputStream is = code == 200 ? conn.getInputStream() : conn.getErrorStream();
                String resp = new String(is.readAllBytes(), "UTF-8");
                conn.disconnect();
                org.json.JSONObject json = new org.json.JSONObject(resp);
                if (json.has("payment_url")) {
                    String paymentUrl = json.getString("payment_url");
                    pendingZcOrderId = json.getString("order_id");
                    getPrefs().edit().putString("zc_order_id", pendingZcOrderId).apply();
                    zcPollCount = 0;
                    runOnUiThread(() -> {
                        android.content.Intent intent = new android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(paymentUrl));
                        startActivity(intent);
                    });
                } else {
                    String err = json.optString("error", "فشل الاتصال");
                    runOnUiThread(() -> Toast.makeText(this, err, Toast.LENGTH_LONG).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "خطأ في الاتصال بالخادم", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void startZainCashPolling(String orderId) {
        zcPollHandler.removeCallbacksAndMessages(null);
        zcPollCount = 0;
        pollZainCashStatus(orderId);
    }

    private void pollZainCashStatus(String orderId) {
        if (zcPollCount >= ZC_MAX_POLLS) return;
        zcPollCount++;
        new Thread(() -> {
            try {
                org.json.JSONObject body = new org.json.JSONObject();
                body.put("order_id", orderId);
                java.net.URL url = new java.net.URL(API_BASE + "/api/zaincash/status");
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.getOutputStream().write(body.toString().getBytes("UTF-8"));
                String resp = new String(conn.getInputStream().readAllBytes(), "UTF-8");
                conn.disconnect();
                org.json.JSONObject json = new org.json.JSONObject(resp);
                String status = json.optString("status");
                if ("paid".equals(status)) {
                    String expiresAt = json.optString("expires_at", "2099-12-31 23:59");
                    getPrefs().edit()
                        .putString("premium_expires", expiresAt)
                        .remove("zc_order_id")
                        .apply();
                    pendingZcOrderId = null;
                    runOnUiThread(() -> {
                        refreshPremiumButton();
                        Toast.makeText(this, "✅ تم تفعيل Premium بنجاح!", Toast.LENGTH_LONG).show();
                    });
                } else if ("pending".equals(status)) {
                    zcPollHandler.postDelayed(() -> pollZainCashStatus(orderId), 5000);
                }
            } catch (Exception e) {
                zcPollHandler.postDelayed(() -> pollZainCashStatus(orderId), 5000);
            }
        }).start();
    }

    private void showRedeemCodeDialog() {
        android.widget.EditText codeInput = new android.widget.EditText(this);
        codeInput.setHint("VIP-XXXX-XXXX");
        codeInput.setAllCaps(true);
        int dp16 = (int)(16 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(dp16, dp16, dp16, 0);
        container.addView(codeInput);

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("أدخل كود التفعيل")
            .setView(container)
            .setPositiveButton("تفعيل", (d, w) -> {
                String code = codeInput.getText().toString().trim().toUpperCase();
                if (code.isEmpty()) return;
                redeemCode(code);
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void redeemCode(String code) {
        new Thread(() -> {
            try {
                org.json.JSONObject body = new org.json.JSONObject();
                body.put("code", code);
                java.net.URL url = new java.net.URL(API_BASE + "/api/redeem-code");
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.getOutputStream().write(body.toString().getBytes("UTF-8"));
                int httpCode = conn.getResponseCode();
                java.io.InputStream is = httpCode == 200 ? conn.getInputStream() : conn.getErrorStream();
                String resp = new String(is.readAllBytes(), "UTF-8");
                conn.disconnect();
                org.json.JSONObject json = new org.json.JSONObject(resp);
                if (httpCode == 200 && json.has("expires_at")) {
                    String expiresAt = json.getString("expires_at");
                    getPrefs().edit().putString("premium_expires", expiresAt).apply();
                    runOnUiThread(() -> {
                        refreshPremiumButton();
                        Toast.makeText(this, "✅ تم تفعيل الاشتراك!", Toast.LENGTH_LONG).show();
                    });
                } else {
                    String err = json.optString("error", "كود غير صحيح");
                    runOnUiThread(() -> Toast.makeText(this, err, Toast.LENGTH_LONG).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "خطأ في الاتصال", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult result,
                                   java.util.List<Purchase> purchases) {
        if (result.getResponseCode() == BillingClient.BillingResponseCode.OK
                && purchases != null) {
            for (Purchase purchase : purchases) {
                if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                    acknowledgePurchase(purchase);
                    getPrefs().edit()
                            .putString("premium_expires", "2099-12-31 23:59")
                            .apply();
                    runOnUiThread(() -> {
                        refreshPremiumButton();
                        Toast.makeText(this, "✅ تم تفعيل الاشتراك بنجاح!", Toast.LENGTH_LONG).show();
                    });
                }
            }
        } else if (result.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED) {
            Toast.makeText(this, "تم إلغاء الاشتراك", Toast.LENGTH_SHORT).show();
        }
    }

    private void acknowledgePurchase(Purchase purchase) {
        if (purchase.isAcknowledged()) return;
        AcknowledgePurchaseParams params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.getPurchaseToken())
                .build();
        billingClient.acknowledgePurchase(params, r -> {});
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (billingClient != null) billingClient.endConnection();
    }

    private boolean isPremiumActive() {
        SharedPreferences p = getPrefs();
        String exp = p.getString("premium_expires", "");
        if (exp.isEmpty()) return false;
        try {
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US);
            java.util.Date expDate = sdf.parse(exp);
            return expDate != null && expDate.after(new java.util.Date());
        } catch (Exception e) { return false; }
    }

    private void incrementDownloadCount() {
        String today = todayKey();
        SharedPreferences p = getPrefs();
        int count = today.equals(p.getString("dl_date", "")) ? p.getInt("dl_count", 0) : 0;
        p.edit().putString("dl_date", today).putInt("dl_count", count + 1).apply();

        int total = p.getInt("total_downloads", 0) + 1;
        p.edit().putInt("total_downloads", total).apply();
        if (total == 3 || total == 10 || total == 30) {
            requestReview();
        }
    }

    private void requestReview() {
        ReviewManager manager = ReviewManagerFactory.create(this);
        manager.requestReviewFlow().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                ReviewInfo reviewInfo = task.getResult();
                manager.launchReviewFlow(this, reviewInfo);
            }
        });
    }

    private String todayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Download history
    // ══════════════════════════════════════════════════════════════════════════

    private void saveHistory(String title, String platform) {
        try {
            SharedPreferences p = getPrefs();
            JSONArray arr = new JSONArray(p.getString("dl_history", "[]"));
            JSONObject entry = new JSONObject();
            entry.put("title", title);
            entry.put("platform", platform);
            entry.put("time", System.currentTimeMillis());
            // Prepend new entry
            JSONArray updated = new JSONArray();
            updated.put(entry);
            for (int i = 0; i < arr.length() && i < MAX_HISTORY - 1; i++) {
                updated.put(arr.getJSONObject(i));
            }
            p.edit().putString("dl_history", updated.toString()).apply();
            runOnUiThread(this::refreshHistory);
        } catch (Exception ignored) {}
    }

    private void refreshHistory() {
        try {
            SharedPreferences p = getPrefs();
            JSONArray arr = new JSONArray(p.getString("dl_history", "[]"));
            if (arr.length() == 0) {
                historySection.setVisibility(View.GONE);
                return;
            }

            historyList.removeAllViews();
            historySection.setVisibility(View.VISIBLE);

            for (int i = 0; i < arr.length(); i++) {
                JSONObject e = arr.getJSONObject(i);
                String title    = e.optString("title", "");
                String platform = e.optString("platform", "");

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(8), 0, dp(8));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
                row.setLayoutParams(lp);

                TextView dot = new TextView(this);
                dot.setText("📥");
                dot.setTextSize(14);
                dot.setPadding(0, 0, dp(10), 0);

                LinearLayout info = new LinearLayout(this);
                info.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                info.setLayoutParams(ilp);

                TextView tv = new TextView(this);
                tv.setText(title.isEmpty() ? "فيديو" : title);
                tv.setTextSize(13);
                tv.setTextColor(currentTheme().textPrimaryColor);
                tv.setMaxLines(1);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);

                TextView plat = new TextView(this);
                plat.setText(platform);
                plat.setTextSize(11);
                plat.setTextColor(currentTheme().textSecondaryColor);

                info.addView(tv);
                info.addView(plat);
                row.addView(dot);
                row.addView(info);
                historyList.addView(row);

                // Divider (not on last item)
                if (i < arr.length() - 1) {
                    View div = new View(this);
                    LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1);
                    div.setLayoutParams(dp1);
                    div.setBackgroundColor(currentTheme().dividerColor);
                    historyList.addView(div);
                }
            }
        } catch (Exception ignored) {}
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Download
    // ══════════════════════════════════════════════════════════════════════════

    private void beginDownload() {
        if (!downloadPending || pendingDlUrl == null) return;
        downloadPending = false;
        String url  = pendingDlUrl;
        String name = pendingDlFilename != null ? pendingDlFilename : "video.mp4";

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_PERM_CODE);
            return;
        }
        showProgressSection(true, name);
        new Thread(() -> {
            AppOpenAdManager.suppressAd = true;
            doDownload(url, name);
        }).start();
    }

    private void doDownload(String url, String filename) {
        int notifId = filename.hashCode();
        NotificationManagerCompat nm = NotificationManagerCompat.from(this);
        android.graphics.Bitmap appIcon = android.graphics.BitmapFactory.decodeResource(
            getResources(), R.mipmap.ic_launcher);
        NotificationCompat.Builder nb = new NotificationCompat.Builder(this, NotificationReceiver.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setLargeIcon(appIcon)
            .setContentTitle(filename)
            .setContentText("جاري التحميل...")
            .setProgress(100, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true);
        try { nm.notify(notifId, nb.build()); } catch (Exception ignored) {}

        Uri[] resultUri = {null};
        boolean ok = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            ? downloadMediaStore(url, filename, notifId, nb, nm, resultUri)
            : downloadFileSystem(url, filename, notifId, nb, nm, resultUri);

        nm.cancel(notifId);
        AppOpenAdManager.suppressAd = false;
        sendDownloadEvent(ok);
        if (ok) {
            incrementDownloadCount();
            Uri fu = resultUri[0];
            if (!isDestroyed() && !isFinishing()) runOnUiThread(() -> {
                showProgressSection(false, null);
                showSuccessDialog(fu, filename);
            });
        } else {
            if (!isDestroyed() && !isFinishing()) runOnUiThread(() -> { showProgressSection(false, null); showError("فشل التحميل، حاول مجدداً"); });
        }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.Q)
    private boolean downloadMediaStore(String url, String filename, int notifId,
            NotificationCompat.Builder nb, NotificationManagerCompat nm, Uri[] out) {
        String mime = mimeFor(filename);
        boolean isImage = mime.startsWith("image/");
        Uri collectionUri = isImage
            ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String displayNameCol = isImage ? MediaStore.Images.Media.DISPLAY_NAME : MediaStore.Downloads.DISPLAY_NAME;
        String mimeCol        = isImage ? MediaStore.Images.Media.MIME_TYPE    : MediaStore.Downloads.MIME_TYPE;
        String pathCol        = isImage ? MediaStore.Images.Media.RELATIVE_PATH: MediaStore.Downloads.RELATIVE_PATH;
        String pendingCol     = isImage ? MediaStore.Images.Media.IS_PENDING   : MediaStore.Downloads.IS_PENDING;
        String sizeCol        = isImage ? MediaStore.Images.Media.SIZE         : MediaStore.Downloads.SIZE;
        String relPath        = isImage
            ? (Environment.DIRECTORY_DCIM + "/NazzilhaPlus")
            : (Environment.DIRECTORY_DOWNLOADS + "/NazzilhaPlus");

        Uri dlUri = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                long existing = 0;
                if (dlUri == null) {
                    ContentValues cv = new ContentValues();
                    cv.put(displayNameCol, filename);
                    cv.put(mimeCol, mime);
                    cv.put(pathCol, relPath);
                    cv.put(pendingCol, 1);
                    dlUri = getContentResolver().insert(collectionUri, cv);
                    if (dlUri == null) return false;
                } else {
                    android.database.Cursor c = getContentResolver().query(
                        dlUri, new String[]{sizeCol}, null, null, null);
                    if (c != null) { if (c.moveToFirst()) existing = c.getLong(0); c.close(); }
                }
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
                conn.setConnectTimeout(30_000); conn.setReadTimeout(60_000); conn.connect();
                int code = conn.getResponseCode();
                if (code != 200 && code != 206) break;
                long total = existing + conn.getContentLengthLong();
                String mode = (code == 206 && existing > 0) ? "wa" : "w";
                try (InputStream in = conn.getInputStream();
                     OutputStream os = getContentResolver().openOutputStream(dlUri, mode)) {
                    if (os == null) break;
                    byte[] buf = new byte[8192]; int read; long done = existing;
                    while ((read = in.read(buf)) != -1) {
                        os.write(buf, 0, read); done += read;
                        if (total > 0) {
                            int pct = (int)(done * 100L / total);
                            if (!isDestroyed() && !isFinishing()) runOnUiThread(() -> updateProgress(pct));
                            nb.setProgress(100, pct, false).setContentText(pct + "%");
                            try { nm.notify(notifId, nb.build()); } catch (Exception ig) {}
                        }
                    }
                }
                ContentValues cv2 = new ContentValues();
                cv2.put(pendingCol, 0);
                getContentResolver().update(dlUri, cv2, null, null);
                out[0] = dlUri;
                return true;
            } catch (Exception e) {
                Log.e(TAG, "dl attempt " + attempt + ": " + e.getMessage());
                if (attempt < 4) try { Thread.sleep(2000L * (attempt + 1)); } catch (InterruptedException ig) {}
            }
        }
        if (dlUri != null) try { getContentResolver().delete(dlUri, null, null); } catch (Exception ig) {}
        return false;
    }

    private boolean downloadFileSystem(String url, String filename, int notifId,
            NotificationCompat.Builder nb, NotificationManagerCompat nm, Uri[] out) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NazzilhaPlus");
        dir.mkdirs();
        File file = new File(dir, filename);
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                long existing = file.exists() ? file.length() : 0;
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
                conn.setConnectTimeout(30_000); conn.setReadTimeout(60_000); conn.connect();
                int code = conn.getResponseCode();
                if (code != 200 && code != 206) break;
                long total = existing + conn.getContentLengthLong();
                try (InputStream in = conn.getInputStream();
                     FileOutputStream fos = new FileOutputStream(file, code == 206 && existing > 0)) {
                    byte[] buf = new byte[8192]; int read; long done = existing;
                    while ((read = in.read(buf)) != -1) {
                        fos.write(buf, 0, read); done += read;
                        if (total > 0) {
                            int pct = (int)(done * 100L / total);
                            if (!isDestroyed() && !isFinishing()) runOnUiThread(() -> updateProgress(pct));
                            nb.setProgress(100, pct, false).setContentText(pct + "%");
                            try { nm.notify(notifId, nb.build()); } catch (Exception ig) {}
                        }
                    }
                }
                Uri[] scanned = {null};
                Object lock = new Object();
                MediaScannerConnection.scanFile(this, new String[]{file.getAbsolutePath()}, null, (p, u) -> {
                    scanned[0] = u; synchronized (lock) { lock.notifyAll(); }
                });
                synchronized (lock) { try { lock.wait(3000); } catch (InterruptedException ig) {} }
                out[0] = scanned[0] != null ? scanned[0] : Uri.fromFile(file);
                return true;
            } catch (Exception e) {
                Log.e(TAG, "dl attempt " + attempt + ": " + e.getMessage());
                if (attempt < 4) try { Thread.sleep(2000L * (attempt + 1)); } catch (InterruptedException ig) {}
            }
        }
        return false;
    }

    private void showSuccessDialog(Uri fileUri, String filename) {
        androidx.appcompat.app.AlertDialog.Builder d =
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("✅ اكتمل التحميل")
                .setMessage("تم الحفظ في Downloads/NazzilhaPlus")
                .setNegativeButton("حسناً", null);
        if (fileUri != null) {
            d.setPositiveButton("فتح الملف", (dlg, w) -> {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(fileUri, mimeFor(filename != null ? filename : "video.mp4"));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(i); } catch (Exception ignored) {}
            });
        }
        d.show();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  UI helpers
    // ══════════════════════════════════════════════════════════════════════════

    private void setLoading(boolean on) {
        loadingSpinner.setVisibility(on ? View.VISIBLE : View.GONE);
        fetchBtn.setEnabled(!on);
        fetchBtn.setAlpha(on ? 0.6f : 1f);
    }

    private void showError(String msg) {
        errorBox.setText("⚠ " + msg);
        errorBox.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        errorBox.setVisibility(View.GONE);
    }

    private void hideResult() {
        resultCard.setVisibility(View.GONE);
        progressSection.setVisibility(View.GONE);
        hintCard.setVisibility(View.VISIBLE);
    }

    private void showProgressSection(boolean on, String filename) {
        progressSection.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            downloadProgress.setProgress(0);
            progressPercent.setText("0%");
            if (filename != null) downloadFilename.setText(filename);
        }
    }

    private void updateProgress(int pct) {
        downloadProgress.setProgress(pct);
        progressPercent.setText(pct + "%");
    }

    private int dp(int dp) {
        return (int)(dp * getResources().getDisplayMetrics().density);
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Permissions
    // ══════════════════════════════════════════════════════════════════════════

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 200);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] perms, @NonNull int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == STORAGE_PERM_CODE && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            beginDownload();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Utilities
    // ══════════════════════════════════════════════════════════════════════════

    // ══════════════════════════════════════════════════════════════════════════
    //  Analytics
    // ══════════════════════════════════════════════════════════════════════════

    private String getOrCreateDeviceId() {
        String id = getPrefs().getString("device_id", "");
        if (id.isEmpty()) {
            String raw = android.provider.Settings.Secure.getString(
                getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
            try {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                byte[] hash = md.digest((raw != null ? raw : java.util.UUID.randomUUID().toString()).getBytes("UTF-8"));
                StringBuilder sb = new StringBuilder();
                for (byte b : hash) sb.append(String.format("%02x", b));
                id = sb.toString();
            } catch (Exception e) {
                id = java.util.UUID.randomUUID().toString().replace("-", "");
            }
            getPrefs().edit().putString("device_id", id).apply();
        }
        return id;
    }

    private String getCountryCode() {
        try {
            android.telephony.TelephonyManager tm =
                (android.telephony.TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                String net = tm.getNetworkCountryIso();
                if (net != null && !net.isEmpty()) return net.toUpperCase();
                String sim = tm.getSimCountryIso();
                if (sim != null && !sim.isEmpty()) return sim.toUpperCase();
            }
        } catch (Exception ignored) {}
        return "";
    }

    void sendSessionPing() {
        long lastPing = getPrefs().getLong("last_ping_ms", 0);
        if (System.currentTimeMillis() - lastPing < 4 * 60 * 60 * 1000L) return;
        getPrefs().edit().putLong("last_ping_ms", System.currentTimeMillis()).apply();
        String deviceId = getOrCreateDeviceId();
        String country  = getCountryCode();
        String version  = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        final String body = "{\"device_id\":" + org.json.JSONObject.quote(deviceId) +
            ",\"country\":" + org.json.JSONObject.quote(country) +
            ",\"app_version\":" + org.json.JSONObject.quote(version) + "}";
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                    new java.net.URL(API_BASE + "/api/app-ping").openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                c.setConnectTimeout(10_000);
                c.setReadTimeout(10_000);
                c.getOutputStream().write(body.getBytes("UTF-8"));
                c.getResponseCode();
                c.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    private void sendDownloadEvent(boolean success) {
        final String body = "{\"device_id\":" + org.json.JSONObject.quote(getOrCreateDeviceId()) +
            ",\"success\":" + success +
            ",\"platform\":" + org.json.JSONObject.quote(pendingPlatform) + "}";
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                    new java.net.URL(API_BASE + "/api/analytics/download").openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                c.setConnectTimeout(10_000);
                c.setReadTimeout(10_000);
                c.getOutputStream().write(body.getBytes("UTF-8"));
                c.getResponseCode();
                c.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    private SharedPreferences getPrefs() {
        return getSharedPreferences("nazzilha_prefs", MODE_PRIVATE);
    }

    private String sanitizeFilename(String title) {
        if (title == null || title.isEmpty()) return "video";
        return title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
    }

    private boolean isSafeUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        try {
            java.net.URL u = new java.net.URL(url);
            String protocol = u.getProtocol();
            return protocol.equals("https") || protocol.equals("http");
        } catch (Exception e) { return false; }
    }

    private String mimeFor(String filename) {
        if (filename.endsWith(".mp3")) return "audio/mpeg";
        if (filename.endsWith(".m4a")) return "audio/mp4";
        if (filename.endsWith(".aac")) return "audio/aac";
        if (filename.endsWith(".jpg") || filename.endsWith(".jpeg")) return "image/jpeg";
        if (filename.endsWith(".png")) return "image/png";
        if (filename.endsWith(".webp")) return "image/webp";
        return "video/mp4";
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Occasions (seasonal greetings)
    // ══════════════════════════════════════════════════════════════════════════

    private static final long OCCASION_CACHE_MS = 6 * 60 * 60 * 1000L; // 6 hours

    private void fetchOccasion() {
        SharedPreferences p = getPrefs();
        long lastCheck = p.getLong("occasion_ts", 0);
        if (System.currentTimeMillis() - lastCheck < OCCASION_CACHE_MS) {
            String cached = p.getString("occasion_id", "");
            if (!cached.isEmpty()) applyOccasionFromCache(cached);
            return;
        }
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection)
                        new URL(API_BASE + "/api/occasion").openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.connect();
                if (c.getResponseCode() == 200) {
                    java.io.InputStream is = c.getInputStream();
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[1024]; int n;
                    while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                    is.close();
                    JSONObject obj = new JSONObject(baos.toString("UTF-8"));
                    String occ = obj.optString("occasion", "");
                    p.edit()
                        .putString("occasion_id", occ)
                        .putLong("occasion_ts", System.currentTimeMillis())
                        .apply();
                    if (!occ.isEmpty()) {
                        runOnUiThread(() -> applyOccasionFromCache(occ));
                    }
                }
                c.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    private void applyOccasionFromCache(String occasion) {
        int msgRes;
        int bgColor;
        String[] particleEmojis;
        switch (occasion) {
            case "ramadan":
                msgRes = R.string.occasion_ramadan;
                bgColor = 0xFF1A1060; // deep indigo-purple
                particleEmojis = new String[]{"🌙", "⭐", "✨", "🌟", "💫"};
                break;
            case "eid":
                msgRes = R.string.occasion_eid;
                bgColor = 0xFF1B5E20; // deep green
                particleEmojis = new String[]{"🎉", "🎊", "✨", "🌟", "🎆"};
                break;
            case "new_year":
                msgRes = R.string.occasion_new_year;
                bgColor = 0xFF0D1B2A; // midnight blue
                particleEmojis = new String[]{"🎆", "🎇", "✨", "🌟", "🎊"};
                break;
            default:
                occasionBanner.setVisibility(View.GONE);
                return;
        }
        occasionBanner.setBackgroundColor(bgColor);
        occasionBannerText.setText(getString(msgRes));
        occasionBanner.setVisibility(View.VISIBLE);
        showOccasionParticles(particleEmojis);
    }

    private void showOccasionParticles(String[] emojis) {
        android.widget.FrameLayout overlay = new android.widget.FrameLayout(this);
        overlay.setLayoutParams(new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.setClickable(false);
        getWindow().addContentView(overlay,
                new android.view.WindowManager.LayoutParams(
                        android.view.WindowManager.LayoutParams.MATCH_PARENT,
                        android.view.WindowManager.LayoutParams.MATCH_PARENT));

        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(dm);
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;
        java.util.Random rng = new java.util.Random();

        int count = 20;
        for (int i = 0; i < count; i++) {
            String emoji = emojis[rng.nextInt(emojis.length)];
            TextView tv = new TextView(this);
            tv.setText(emoji);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20 + rng.nextInt(16));
            android.widget.FrameLayout.LayoutParams lp =
                    new android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = rng.nextInt(screenW);
            lp.topMargin = -80;
            tv.setLayoutParams(lp);
            overlay.addView(tv);

            long delay = rng.nextInt(2500);
            long duration = 2500 + rng.nextInt(2000);
            android.animation.ObjectAnimator anim = android.animation.ObjectAnimator
                    .ofFloat(tv, "translationY", 0, screenH + 150);
            anim.setDuration(duration);
            anim.setStartDelay(delay);
            anim.setInterpolator(new android.view.animation.AccelerateInterpolator(0.8f));
            anim.start();
        }

        overlay.postDelayed(() -> {
            try {
                android.view.ViewGroup parent = (android.view.ViewGroup) overlay.getParent();
                if (parent != null) parent.removeView(overlay);
            } catch (Exception ignored) {}
        }, 5500);
    }
}
