package cz.approzcestnik;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.EditText;
import android.text.InputType;
import android.content.Intent;
import android.content.ClipData;
import android.view.DragEvent;
import android.content.ActivityNotFoundException;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int CARD_GAP = 4;
    private boolean darkMode;
    private int background;
    private int ink;
    private int muted;
    private int accent;
    private static final String OWNER = "carbik007";
    private final ExecutorService requests = Executors.newFixedThreadPool(3);
    private final ArrayList<App> apps = new ArrayList<>();
    private final ArrayList<App> visibleApps = new ArrayList<>();
    private final ArrayList<Rect> dragSlots = new ArrayList<>();
    private LinearLayout cards;
    private ScrollView scroll;
    private Button tagFilter;
    private String selectedTag = "";
    private App draggedApp;
    private int previewIndex = -1;
    private int dragScrollStep;
    private float dragX;
    private float dragY;
    private int columns;
    private final Runnable dragScroll = new Runnable() {
        @Override public void run() {
            if (dragScrollStep == 0) return;
            int previous = scroll.getScrollY();
            scroll.scrollBy(0, dragScrollStep);
            if (previous != scroll.getScrollY()) previewAt(dragX, dragY);
            scroll.postDelayed(this, 24);
        }
    };
    private boolean resumed;
    private App pendingUpdate;
    private boolean refreshing;
    private Button refresh;
    private int remaining;
    private int failed;

    private static final class App {
        String owner, repo, title, mark, color, packageName;
        String externalApk, fallbackVersion;
        boolean custom, localOnly;
        View card;
        final ArrayList<String> tags = new ArrayList<>();
        JSONObject release;
        TextView details;
    }

    @Override public void onCreate(Bundle state) {
        darkMode = getPreferences(MODE_PRIVATE).getBoolean("dark_mode", true);
        setTheme(darkMode ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        background = darkMode ? 0xff080914 : 0xffe8eff9;
        ink = darkMode ? 0xfff3f2ff : 0xff11254a;
        muted = darkMode ? 0xffb5c2df : 0xff4e5e73;
        accent = darkMode ? 0xff73f8ff : 0xff084b9d;
        checkForAppUpdate();
        getWindow().getDecorView().setSystemUiVisibility(
                darkMode ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(background);
        LinearLayout content = column();
        content.setPadding(dp(8), dp(4), dp(8), dp(6));
        scroll.addView(content);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(scroll);

        LinearLayout header = row();
        header.setPadding(dp(2), 0, 0, dp(3));
        ImageView logo = new ImageView(this);
        logo.setImageResource(cz.approzcestnik.R.drawable.launcher);
        header.addView(logo, new LinearLayout.LayoutParams(dp(32), dp(32)));
        LinearLayout heading = column();
        heading.setPadding(dp(6), 0, dp(4), 0);
        heading.addView(label("App Rozcestník", 18, ink, true));
        heading.addView(label("Verze " + installedVersion(), 11, muted, false));
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        Button theme = button(darkMode ? "☀" : "☾", 20);
        if (darkMode) theme.setTextColor(0xffdfb8ff);
        theme.setContentDescription(darkMode ? "Přepnout na světlý vzhled" : "Přepnout na tmavý vzhled");
        theme.setOnClickListener(v -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("dark_mode", !darkMode).apply();
            recreate();
        });
        header.addView(theme, new LinearLayout.LayoutParams(dp(48), dp(48)));
        refresh = button("↻", 24);
        refresh.setContentDescription("Obnovit verze");
        refresh.setOnClickListener(v -> reload(true));
        header.addView(refresh, new LinearLayout.LayoutParams(dp(48), dp(48)));
        Button add = button("+", 24);
        add.setContentDescription("Přidat aplikaci");
        add.setOnClickListener(v -> showAddDialog());
        header.addView(add, new LinearLayout.LayoutParams(dp(48), dp(48)));
        content.addView(header);

        try (InputStream input = getAssets().open("catalog.json")) {
            JSONArray catalog = new JSONArray(read(input));
            for (int i = 0; i < catalog.length(); i++) {
                addCatalogEntry(catalog.getJSONObject(i), false);
            }
            JSONArray custom = customCatalog();
            for (int i = 0; i < custom.length(); i++) {
                addCatalogEntry(custom.getJSONObject(i), true);
            }
        } catch (Exception error) {
            content.addView(label("Seznam aplikací se nepodařilo načíst.", 16, ink, false));
            refresh.setEnabled(false);
            return;
        }

        restoreOrder();
        selectedTag = getPreferences(MODE_PRIVATE).getString("selected_tag", "");
        tagFilter = button("", 14);
        tagFilter.setOnClickListener(v -> showTagFilter());
        LinearLayout.LayoutParams filterParams = new LinearLayout.LayoutParams(-1, dp(48));
        filterParams.bottomMargin = dp(CARD_GAP);
        content.addView(tagFilter, filterParams);
        cards = column();
        cards.setClipChildren(false);
        content.addView(cards);
        updateTagFilter();
        scroll.setOnDragListener(this::handleCardDrag);
        renderCards();
        if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("scroll_position")));
        reload(false);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("scroll_position", scroll.getScrollY());
    }

    private String installedVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException error) {
            return "—";
        }
    }

    private void checkForAppUpdate() {
        String installedVersion = installedVersion();
        requests.execute(() -> {
            App update = new App();
            update.owner = OWNER;
            update.repo = "App-Rozcestnik";
            update.externalApk = "";
            update.release = new JSONObject();
            JSONObject release = fetchRelease(update);
            if (release == null || !isNewerVersion(release.optString("tag_name"), installedVersion)) return;
            update.release = release;
            if (download(update) == null) return;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                pendingUpdate = update;
                showPendingUpdate();
            });
        });
    }

    static boolean isNewerVersion(String offered, String installed) {
        if (offered == null || installed == null
                || !offered.matches("v?[0-9]+\\.[0-9]+\\.[0-9]+")
                || !installed.matches("[0-9]+\\.[0-9]+\\.[0-9]+")) return false;
        String[] offeredParts = offered.replaceFirst("^v", "").split("\\.");
        String[] installedParts = installed.split("\\.");
        try {
            for (int i = 0; i < offeredParts.length; i++) {
                int comparison = Integer.compare(Integer.parseInt(offeredParts[i]),
                        Integer.parseInt(installedParts[i]));
                if (comparison != 0) return comparison > 0;
            }
        } catch (NumberFormatException error) {
            return false;
        }
        return false;
    }

    private void showPendingUpdate() {
        if (!resumed || pendingUpdate == null) return;
        App update = pendingUpdate;
        pendingUpdate = null;
        String version = update.release.optString("tag_name");
        String apk = download(update);
        new AlertDialog.Builder(this).setTitle("Nová verze App Rozcestníku")
                .setMessage("Je dostupná verze " + version + ".")
                .setNegativeButton("Později", null)
                .setPositiveButton("Stáhnout APK", (dialog, which) -> openUrl(apk))
                .show();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        showPendingUpdate();
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    private void renderCards() {
        cards.removeAllViews();
        visibleApps.clear();
        for (App app : apps) {
            app.card = null;
            app.details = null;
            if (selectedTag.isEmpty() || containsTag(app, selectedTag)) visibleApps.add(app);
        }

        columns = getResources().getConfiguration().screenWidthDp >= 700 ? 2 : 1;
        LinearLayout line = null;
        for (int i = 0; i < visibleApps.size(); i++) {
            if (i % columns == 0) {
                line = row();
                line.setGravity(Gravity.TOP);
                line.setClipChildren(false);
                cards.addView(line);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            params.bottomMargin = dp(CARD_GAP);
            if (columns == 2 && i % columns == 0) params.rightMargin = dp(8);
            App app = visibleApps.get(i);
            app.card = card(app);
            line.addView(app.card, params);
        }
        if (columns == 2 && visibleApps.size() % 2 == 1) {
            line.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
        }
    }

    private boolean containsTag(App app, String key) {
        for (String tag : app.tags) {
            if (tag.toLowerCase(Locale.ROOT).equals(key)) return true;
        }
        return false;
    }

    private LinkedHashMap<String, String> availableTags() {
        LinkedHashMap<String, String> tags = new LinkedHashMap<>();
        for (App app : apps) {
            for (String tag : app.tags) {
                String key = tag.toLowerCase(Locale.ROOT);
                if (!tags.containsKey(key)) tags.put(key, tag);
            }
        }
        return tags;
    }

    private void updateTagFilter() {
        String tag = availableTags().get(selectedTag);
        if (tag == null && !selectedTag.isEmpty()) saveTagFilter("");
        tagFilter.setText(tag == null ? "Tagy: všechny aplikace ▾" : "Tag: " + tag + " ▾");
    }

    private void saveTagFilter(String tag) {
        selectedTag = tag;
        getPreferences(MODE_PRIVATE).edit().putString("selected_tag", tag).apply();
    }

    private void showTagFilter() {
        LinkedHashMap<String, String> tags = availableTags();
        ArrayList<String> keys = new ArrayList<>(tags.keySet());
        ArrayList<String> labels = new ArrayList<>();
        labels.add("Všechny aplikace");
        for (String key : keys) labels.add(tags.get(key));
        new AlertDialog.Builder(this).setTitle("Filtrovat podle tagu")
                .setSingleChoiceItems(labels.toArray(new String[0]), keys.indexOf(selectedTag) + 1,
                        (dialog, index) -> {
                            saveTagFilter(index == 0 ? "" : keys.get(index - 1));
                            updateTagFilter();
                            renderCards();
                            scroll.smoothScrollTo(0, 0);
                            dialog.dismiss();
                        })
                .setNegativeButton("Zrušit", null).show();
    }

    private void editTags(App app) {
        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText input = new EditText(this);
        input.setHint("Tagy oddělené čárkou");
        input.setText(android.text.TextUtils.join(", ", app.tags));
        input.setSelection(input.length());
        form.addView(input);
        new AlertDialog.Builder(this).setTitle("Tagy aplikace " + app.title)
                .setView(form).setNegativeButton("Zrušit", null)
                .setPositiveButton("Uložit", (dialog, which) -> {
                    app.tags.clear();
                    for (String part : input.getText().toString().split(",")) {
                        String tag = part.trim();
                        if (!tag.isEmpty() && !containsTag(app, tag.toLowerCase(Locale.ROOT))) {
                            app.tags.add(tag);
                        }
                    }
                    getPreferences(MODE_PRIVATE).edit().putString("tags/" + orderKey(app),
                            new JSONArray(app.tags).toString()).apply();
                    updateTagFilter();
                    renderCards();
                }).show();
    }

    private String orderKey(App app) {
        // Keep existing card order and tags after migrating PrestaStock to GitHub.
        if (app.owner.equalsIgnoreCase("carbik007") && app.repo.equalsIgnoreCase("PrestaStockMobile")) {
            return "carbik007/prestastock-mobile";
        }
        return (app.owner + "/" + app.repo).toLowerCase(Locale.ROOT);
    }

    private void restoreOrder() {
        try {
            JSONArray saved = new JSONArray(getPreferences(MODE_PRIVATE).getString("card_order", "[]"));
            ArrayList<App> ordered = new ArrayList<>();
            for (int i = 0; i < saved.length(); i++) {
                String key = saved.optString(i);
                for (App app : apps) {
                    if (orderKey(app).equals(key) && !ordered.contains(app)) {
                        ordered.add(app);
                        break;
                    }
                }
            }
            apps.removeAll(ordered);
            apps.addAll(0, ordered);
        } catch (org.json.JSONException ignored) {
            // Use the catalog order.
        }
    }

    private boolean beginCardDrag(App app) {
        if (visibleApps.size() < 2 || draggedApp != null) return false;
        int[] origin = new int[2];
        cards.getLocationOnScreen(origin);
        int[] position = new int[2];
        dragSlots.clear();
        for (App visible : visibleApps) {
            View card = visible.card;
            card.getLocationOnScreen(position);
            int x = position[0] - origin[0];
            int y = position[1] - origin[1];
            dragSlots.add(new Rect(x, y, x + card.getWidth(), y + card.getHeight()));
        }
        draggedApp = app;
        previewIndex = visibleApps.indexOf(app);
        View card = app.card;
        boolean started = card.startDrag(ClipData.newPlainText("", ""),
                new View.DragShadowBuilder(card), app, 0);
        if (started) card.setAlpha(0f);
        else clearDragPreview();
        return started;
    }

    private boolean handleCardDrag(View view, DragEvent event) {
        if (draggedApp == null || event.getLocalState() != draggedApp) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                dragX = event.getX();
                dragY = event.getY();
                previewAt(dragX, dragY);
                int edge = dp(48);
                int step = dragY < scroll.getPaddingTop() + edge ? -dp(12)
                        : dragY > scroll.getHeight() - scroll.getPaddingBottom() - edge ? dp(12) : 0;
                if (step != dragScrollStep) {
                    stopDragScroll();
                    dragScrollStep = step;
                    if (step != 0) scroll.post(dragScroll);
                }
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                stopDragScroll();
                return true;
            case DragEvent.ACTION_DROP:
                stopDragScroll();
                int destination = dragIndexAt(event.getX(), event.getY());
                if (destination < 0) return false;
                if (destination != visibleApps.indexOf(draggedApp)) {
                    ArrayList<App> reordered = previewOrder(destination);
                    int next = 0;
                    for (int i = 0; i < apps.size(); i++) {
                        if (apps.get(i).card != null) apps.set(i, reordered.get(next++));
                    }
                    JSONArray order = new JSONArray();
                    for (App app : apps) order.put(orderKey(app));
                    getPreferences(MODE_PRIVATE).edit().putString("card_order", order.toString()).apply();
                    clearDragPreview();
                    renderCards();
                }
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                clearDragPreview();
                for (App app : visibleApps) updateDetails(app);
                return true;
            default:
                return true;
        }
    }

    private int dragIndexAt(float x, float y) {
        int[] scrollOrigin = new int[2];
        int[] cardsOrigin = new int[2];
        scroll.getLocationOnScreen(scrollOrigin);
        cards.getLocationOnScreen(cardsOrigin);
        x += scrollOrigin[0] - cardsOrigin[0];
        y += scrollOrigin[1] - cardsOrigin[1];
        if (x < 0 || x >= cards.getWidth() || y < 0 || y >= cards.getHeight()) return -1;

        int nearest = -1;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < dragSlots.size(); i++) {
            Rect slot = dragSlots.get(i);
            if (slot.contains((int) x, (int) y)) return i;
            float dx = Math.max(0, Math.max(slot.left - x, x - slot.right));
            float dy = Math.max(0, Math.max(slot.top - y, y - slot.bottom));
            float distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                nearest = i;
            }
        }
        return nearest;
    }

    private ArrayList<App> previewOrder(int destination) {
        ArrayList<App> reordered = new ArrayList<>(visibleApps);
        reordered.remove(draggedApp);
        reordered.add(destination, draggedApp);
        return reordered;
    }

    private void previewAt(float x, float y) {
        int destination = dragIndexAt(x, y);
        if (destination < 0 || destination == previewIndex) return;
        previewIndex = destination;
        ArrayList<App> reordered = previewOrder(destination);
        int top = dragSlots.get(0).top;
        int rowHeight = 0;
        for (int i = 0; i < reordered.size(); i++) {
            App app = reordered.get(i);
            Rect origin = dragSlots.get(visibleApps.indexOf(app));
            Rect slot = dragSlots.get(i);
            if (app != draggedApp) {
                app.card.animate().translationX(slot.left - origin.left)
                        .translationY(top - origin.top).setDuration(150).start();
            }
            rowHeight = Math.max(rowHeight, origin.height());
            if ((i + 1) % columns == 0) {
                top += rowHeight + dp(CARD_GAP);
                rowHeight = 0;
            }
        }
    }

    private void clearDragPreview() {
        stopDragScroll();
        for (App app : visibleApps) {
            app.card.animate().cancel();
            app.card.setTranslationX(0);
            app.card.setTranslationY(0);
        }
        if (draggedApp != null) draggedApp.card.setAlpha(1f);
        draggedApp = null;
        previewIndex = -1;
        dragSlots.clear();
    }

    private void stopDragScroll() {
        dragScrollStep = 0;
        scroll.removeCallbacks(dragScroll);
    }

    private JSONArray customCatalog() throws org.json.JSONException {
        return new JSONArray(getPreferences(MODE_PRIVATE).getString("custom_catalog", "[]"));
    }

    private void addCatalogEntry(JSONObject item, boolean custom) throws org.json.JSONException {
        App app = new App();
        app.owner = item.optString("owner", OWNER);
        app.repo = item.getString("repo");
        app.packageName = item.optString("packageName");
        app.title = item.getString("title");
        app.mark = item.getString("mark");
        app.color = item.getString("color");
        app.release = item.getJSONObject("release");
        app.custom = custom;
        app.localOnly = item.optBoolean("localOnly");
        app.externalApk = item.optString("externalApk");
        app.fallbackVersion = item.optString("fallbackVersion");
        if (custom) {
            for (App existing : apps) {
                if (orderKey(existing).equals(orderKey(app))) return;
            }
        }
        try {
            JSONArray tags = new JSONArray(getPreferences(MODE_PRIVATE)
                    .getString("tags/" + orderKey(app), "[]"));
            for (int i = 0; i < tags.length(); i++) app.tags.add(tags.getString(i));
        } catch (org.json.JSONException ignored) {
            app.tags.clear();
        }
        String cached = getPreferences(MODE_PRIVATE).getString(cacheKey(app), null);
        if (cached != null) {
            try {
                JSONObject cachedRelease = new JSONObject(cached);
                if (cachedRelease.has("tag_name") || !app.release.has("tag_name")) {
                    app.release = cachedRelease;
                }
            } catch (org.json.JSONException ignored) {
                // Use the bundled release.
            }
        }
        apps.add(app);
    }

    private String cacheKey(App app) {
        return app.custom ? app.owner + "/" + app.repo : app.repo;
    }

    private void showAddDialog() {
        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Název aplikace (volitelný)");
        form.addView(name);
        EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://github.com/účet/repozitář");
        form.addView(url);
        EditText packageName = new EditText(this);
        packageName.setSingleLine(true);
        packageName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        packageName.setHint("ID balíčku Android (volitelné)");
        form.addView(packageName);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Přidat aplikaci")
                .setView(form).setNegativeButton("Zrušit", null)
                .setPositiveButton("Přidat", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String address = url.getText().toString().trim();
            java.util.regex.Matcher match = java.util.regex.Pattern.compile(
                    "(?i)https://github\\.com/([a-z0-9-]+)/([a-z0-9_.-]+)(?:/.*)?").matcher(address);
            if (!match.matches() || match.group(2).equals(".") || match.group(2).equals("..")) {
                url.setError("Zadejte odkaz na veřejný repozitář GitHubu.");
                return;
            }
            String owner = match.group(1);
            String repo = match.group(2);
            if (repo.endsWith(".git")) repo = repo.substring(0, repo.length() - 4);
            if (repo.isEmpty() || repo.equals(".") || repo.equals("..")) {
                url.setError("Zadejte název repozitáře.");
                return;
            }
            for (App app : apps) {
                if (app.owner.equalsIgnoreCase(owner) && app.repo.equalsIgnoreCase(repo)) {
                    url.setError("Tato aplikace už je v seznamu.");
                    return;
                }
            }
            String title = name.getText().toString().trim();
            if (title.isEmpty()) title = repo;
            String packageId = packageName.getText().toString().trim();
            if (!packageId.isEmpty() && !packageId.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")) {
                packageName.setError("Zadejte ID balíčku, například cz.fleetcore.app.");
                return;
            }
            try {
                JSONArray entries = customCatalog();
                entries.put(new JSONObject().put("owner", owner).put("repo", repo)
                        .put("packageName", packageId).put("title", title).put("mark", title.substring(0,
                                title.offsetByCodePoints(0, Math.min(2, title.codePointCount(0, title.length()))))
                                .toUpperCase(Locale.ROOT))
                        .put("color", "#254784").put("release", new JSONObject()));
                getPreferences(MODE_PRIVATE).edit().putString("custom_catalog", entries.toString()).apply();
                dialog.dismiss();
                recreate();
            } catch (org.json.JSONException error) {
                Toast.makeText(this, "Aplikaci se nepodařilo uložit.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void removeCustomApp(App app) {
        new AlertDialog.Builder(this).setMessage("Odebrat položku „" + app.title + "“ z rozcestníku?")
                .setNegativeButton("Zrušit", null).setPositiveButton("Odebrat", (dialog, which) -> {
                    try {
                        JSONArray entries = customCatalog();
                        for (int i = 0; i < entries.length(); i++) {
                            JSONObject item = entries.getJSONObject(i);
                            if (app.owner.equals(item.getString("owner"))
                                    && app.repo.equals(item.getString("repo"))) {
                                entries.remove(i);
                                break;
                            }
                        }
                        getPreferences(MODE_PRIVATE).edit().putString("custom_catalog", entries.toString())
                                .remove(cacheKey(app)).apply();
                        recreate();
                    } catch (org.json.JSONException error) {
                        Toast.makeText(this, "Položku se nepodařilo odebrat.", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private View card(App app) {
        LinearLayout card = row();
        card.setPadding(dp(8), dp(3), dp(6), dp(3));
        GradientDrawable surface = rounded(darkMode ? 0xff10152a : Color.WHITE, 12);
        surface.setStroke(dp(1), darkMode ? 0xff476184 : 0xffd5deeb);
        card.setBackground(surface);
        int iconSize = dp(48);
        View appIcon = icon(app);
        appIcon.setContentDescription("Otevřít aplikaci: " + app.title);
        appIcon.setFocusable(true);
        appIcon.setOnClickListener(v -> launchApp(app));
        card.addView(appIcon, new LinearLayout.LayoutParams(iconSize, iconSize));

        LinearLayout info = column();
        info.setPadding(dp(7), 0, 0, 0);
        info.addView(label(app.title, 16, ink, true));
        app.details = label("", 12, muted, false);
        info.addView(app.details);
        updateDetails(app);
        card.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        if (!app.tags.isEmpty()) {
            info.addView(label(android.text.TextUtils.join(" · ", app.tags), 13, accent, false));
        }
        card.setOnLongClickListener(v -> beginCardDrag(app));
        if (app.custom) {
            appIcon.setOnLongClickListener(v -> {
                removeCustomApp(app);
                return true;
            });
        }

        LinearLayout actions = row();
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        info.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        Button tags = button("Tagy", 13);
        tags.setContentDescription("Upravit tagy: " + app.title);
        tags.setOnClickListener(v -> editTags(app));
        LinearLayout.LayoutParams tagsParams = new LinearLayout.LayoutParams(-2, dp(48));
        if (!app.localOnly) tagsParams.rightMargin = dp(6);
        actions.addView(tags, tagsParams);
        if (app.localOnly) return card;

        Button share = button("Sdílet", 13);
        share.setContentDescription("Sdílet odkaz: " + app.title);
        share.setOnClickListener(v -> share(app));
        actions.addView(share, new LinearLayout.LayoutParams(-2, dp(48)));

        Button github = button("GitHub", 13);
        github.setContentDescription("Otevřít GitHub: " + app.title);
        github.setOnClickListener(v -> openUrl(releasePage(app)));
        LinearLayout.LayoutParams githubParams = new LinearLayout.LayoutParams(-2, dp(48));
        githubParams.leftMargin = dp(6);
        actions.addView(github, githubParams);
        return card;
    }

    private View icon(App app) {
        if (app.repo.equals("Znamkovnik") && app.owner.equals("carbik007")) {
            ImageView view = new ImageView(this);
            view.setImageResource(cz.approzcestnik.R.drawable.znamkovnik);
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            return view;
        }
        if (app.repo.equals("PTS-Menu")) {
            ImageView view = new ImageView(this);
            view.setImageResource(cz.approzcestnik.R.drawable.pts_menu);
            return view;
        }
        try (InputStream image = getAssets().open(app.repo + ".icon")) {
            android.graphics.Bitmap bitmap = BitmapFactory.decodeStream(image);
            if (bitmap != null) {
                ImageView view = new ImageView(this);
                view.setImageBitmap(bitmap);
                view.setScaleType(ImageView.ScaleType.FIT_CENTER);
                return view;
            }
        } catch (java.io.IOException ignored) {
            // Use a letter mark when source artwork is unavailable.
        }
        TextView fallback = label(app.mark, 24, Color.WHITE, true);
        fallback.setGravity(Gravity.CENTER);
        fallback.setBackground(rounded(Color.parseColor(app.color), 13));
        return fallback;
    }

    private void updateDetails(App app) {
        if (app.details == null || draggedApp != null) return;
        if (app.localOnly) {
            try {
                String version = getPackageManager().getPackageInfo(app.packageName, 0).versionName;
                app.details.setText("Nainstalovaná verze " + version);
            } catch (android.content.pm.PackageManager.NameNotFoundException error) {
                app.details.setText("Aplikace není nainstalovaná");
            }
            return;
        }
        if (!app.release.has("tag_name")) {
            if (!app.fallbackVersion.isEmpty()) {
                app.details.setText(app.fallbackVersion + " · APK ke stažení");
                return;
            }
            app.details.setText(app.release.optBoolean("no_release") || !app.custom
                    ? "Vydání zatím není k dispozici" : "Vydání zatím neověřeno");
            return;
        }
        String date = app.release.optString("published_at");
        String shownDate = "Datum vydání neznámé";
        try {
            SimpleDateFormat parser = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            parser.setTimeZone(TimeZone.getTimeZone("UTC"));
            SimpleDateFormat formatter = new SimpleDateFormat("d. M. yyyy", new Locale("cs", "CZ"));
            formatter.setTimeZone(TimeZone.getTimeZone("Europe/Prague"));
            shownDate = formatter.format(parser.parse(date));
        } catch (java.text.ParseException ignored) {
            // Keep the explicit unknown date label.
        }
        String text = app.release.optString("tag_name", "Verze neznámá") + " · " + shownDate;
        if (download(app) == null) text += " · Bez APK";
        app.details.setText(text);
    }

    private String repoPage(App app) {
        return "https://github.com/" + app.owner + "/" + app.repo;
    }

    private String releasePage(App app) {
        return app.release.has("tag_name") ? repoPage(app) + "/releases/latest" : repoPage(app);
    }

    private String download(App app) {
        JSONArray assets = app.release.optJSONArray("assets");
        if (assets == null) return app.externalApk.isEmpty() ? null : app.externalApk;
        String prefix = repoPage(app) + "/releases/download/";
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name").toLowerCase(Locale.ROOT);
            String link = asset.optString("browser_download_url");
            if (name.endsWith(".apk") && link.regionMatches(true, 0, prefix, 0, prefix.length())) return link;
        }
        return app.externalApk.isEmpty() ? null : app.externalApk;
    }

    private void launchApp(App app) {
        if (!app.packageName.isEmpty()) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(app.packageName);
            if (launch != null) {
                try {
                    startActivity(launch);
                    return;
                } catch (ActivityNotFoundException ignored) {
                    // The app may have been removed since the package lookup.
                }
            }
        }
        if (app.localOnly) {
            Toast.makeText(this, "Aplikace není nainstalovaná nebo ji nelze spustit.", Toast.LENGTH_SHORT).show();
            return;
        }
        openUrl(app.externalApk.isEmpty() ? releasePage(app) : app.externalApk);
    }

    private void openUrl(String page) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(page)));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "Odkaz se nepodařilo otevřít.", Toast.LENGTH_SHORT).show();
        }
    }

    private void share(App app) {
        String link = download(app);
        if (link == null) link = releasePage(app);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, (app.title + " " + app.release.optString("tag_name", app.fallbackVersion)).trim() + "\n" + link);
        startActivity(Intent.createChooser(send, "Sdílet odkaz"));
    }

    private void reload(boolean manual) {
        if (refreshing) return;
        refreshing = true;
        remaining = 0;
        for (App app : apps) {
            if (app.localOnly) updateDetails(app);
            else remaining++;
        }
        if (remaining == 0) {
            refreshing = false;
            return;
        }
        failed = 0;
        refresh.setEnabled(false);
        for (App app : apps) {
            if (app.localOnly) continue;
            requests.execute(() -> {
                JSONObject fetched = fetchRelease(app);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (fetched != null) {
                        app.release = fetched;
                        getPreferences(MODE_PRIVATE).edit().putString(cacheKey(app), fetched.toString()).apply();
                        updateDetails(app);
                    } else {
                        failed++;
                    }
                    if (--remaining == 0) {
                        refreshing = false;
                        refresh.setEnabled(true);
                        if (manual) {
                            String message = failed == 0 ? "Verze jsou ověřené."
                                    : "Některé verze se nepodařilo ověřit. Zobrazuji poslední dostupné údaje.";
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                        }
                    }
                });
            });
        }
    }

    private JSONObject fetchRelease(App app) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://api.github.com/repos/" + app.owner + "/" + app.repo + "/releases/latest");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "App-Rozcestnik-Android");
            if (connection.getResponseCode() == 404 && !app.release.has("tag_name")) {
                return new JSONObject().put("no_release", true);
            }
            try (InputStream input = connection.getInputStream()) {
                JSONObject source = new JSONObject(read(input));
                JSONObject release = new JSONObject();
                for (String key : new String[]{"tag_name", "html_url", "published_at"}) {
                    release.put(key, source.getString(key));
                }
                release.put("assets", source.getJSONArray("assets"));
                return release;
            }
        } catch (Exception error) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String read(InputStream input) throws java.io.IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
        return bytes.toString("UTF-8");
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private Button button(String text, int size) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(size);
        button.setTextColor(accent);
        button.setMinimumWidth(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setStateListAnimator(null);
        GradientDrawable buttonSurface = rounded(darkMode ? 0xff172844 : 0xffd7e8ff, 16);
        if (darkMode) buttonSurface.setStroke(dp(1), 0xff38758e);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(darkMode ? 0x3373f8ff : 0x22084b9d),
                new android.graphics.drawable.InsetDrawable(
                        buttonSurface, 0, dp(5), 0, dp(5)), null));
        return button;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDestroy() {
        stopDragScroll();
        requests.shutdownNow();
        super.onDestroy();
    }
}
