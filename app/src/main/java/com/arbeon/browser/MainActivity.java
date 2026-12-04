package com.arbeon.browser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;

public class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int BLUE = 0xFF1A73E8;
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/124.0.0.0 Safari/537.36";
    private static final String GOOGLE_SEARCH = "https://www.google.com/search?q=";

    private static class Tab {
        WebView web;
        String title = "Nova guia";
        String url = "";
        boolean home = true;
        Bitmap thumb;
        Bitmap icon;
    }

    private final ArrayList<Tab> tabs = new ArrayList<>();
    private int cur = -1;
    private SharedPreferences prefs;
    private String defaultUA;

    private TextView tabCount;
    private OmniIcon omniIcon;
    private Glyph pullIndicator;
    private float pullStartY, pullDist;
    private boolean pullArmed;
    private EditText address;
    private ProgressBar progress;
    private FrameLayout webContainer;
    private ScrollView homeView;
    private GridLayout homeGrid;
    private LinearLayout homeMostVisited;
    private TextView homeBmLabel;
    private EditText homeSearch;
    private TextView accountButton;
    private LinearLayout findBar;
    private EditText findInput;
    private TextView findCounter;

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("arbeon", MODE_PRIVATE);
        Fx.init(this);
        buildUi();
        Fx.styleWindow(this);
        WebPrefs.applyBars(this);
        String start = getIntent() != null ? getIntent().getDataString() : null;
        if (start == null || start.isEmpty()) {
            // sem link de fora: volta para o último site visitado
            start = prefs.getString("last_url", null);
        }
        newTab(start);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String d = intent.getDataString();
        if (d != null) newTab(d);
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (Tab t : tabs) t.web.onPause();
        saveLastUrl();
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (Tab t : tabs) t.web.onResume();
    }

    @Override
    protected void onDestroy() {
        for (Tab t : tabs) {
            webContainer.removeView(t.web);
            t.web.destroy();
        }
        tabs.clear();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (findBar != null && findBar.getVisibility() == View.VISIBLE) {
            hideFindBar();
            return;
        }
        Tab t = curTab();
        if (!t.home && t.web.canGoBack()) {
            t.web.goBack();
        } else if (!t.home) {
            t.home = true;
            t.url = "";
            t.title = "Nova guia";
            t.thumb = null;
            show(t);
            renderTabs();
        } else if (tabs.size() > 1) {
            closeTab(t);
        } else {
            super.onBackPressed();
        }
    }

    /** Guarda o último site aberto para reabrir nele quando o app for aberto de novo. */
    private void rememberUrl(String url) {
        if (url == null || url.isEmpty() || url.startsWith("about:") || url.startsWith("data:")) return;
        prefs.edit().putString("last_url", url).apply();
    }

    private void saveLastUrl() {
        try {
            if (cur >= 0 && cur < tabs.size()) {
                Tab t = curTab();
                if (!t.home) rememberUrl(t.url); else prefs.edit().remove("last_url").apply();
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ interface

    private int dp(int v) {
        return Fx.dp(this, v);
    }

    private GradientDrawable rounded(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    /** Azul do Chrome no tema padrão; segue a cor escolhida nos outros temas. */
    private int accentColor() {
        return Fx.hue < 0 ? BLUE : Fx.ACCENT;
    }

    /** Botão redondo claro (usado no indicador de puxar para atualizar). */
    private Glyph roundButton(int type, int color, View.OnClickListener l) {
        Glyph g = new Glyph(this, type, color, 19);
        g.setBackground(Fx.button(this, true));
        Fx.glow(g, 4);
        g.setOnClickListener(l);
        return g;
    }

    /** Efeito de toque redondo sem fundo, como os botões da barra do Chrome. */
    private void ripple(View v) {
        try {
            TypedValue tv = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
                v.setBackgroundResource(tv.resourceId);
            }
        } catch (Exception ignored) {
        }
    }

    private LinearLayout.LayoutParams flatLp() {
        return new LinearLayout.LayoutParams(dp(40), dp(48));
    }

    /** Campo em pílula branca com borda e lupa (usado na tela inicial). */
    private LinearLayout searchPill(EditText field, int heightDp, final GradientDrawable[] bgOut) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), 0, dp(12), 0);
        final GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Fx.WHITE, Fx.FIELD2});
        bg.setCornerRadius(dp(heightDp / 2));
        bg.setStroke(dp(2), Fx.BORDER);
        pill.setBackground(bg);
        Fx.glow(pill, 3);

        Glyph s = new Glyph(this, Glyph.SEARCH, Fx.NAVY, 18);
        s.setClickable(false);
        pill.addView(s, new LinearLayout.LayoutParams(dp(20), dp(20)));

        field.setBackground(null);
        field.setPadding(dp(10), 0, 0, 0);
        field.setTextColor(Fx.NAVY);
        field.setHintTextColor(Fx.HINT);
        field.setOnFocusChangeListener((v, focused) -> bg.setStroke(dp(2), focused ? Fx.GLOW : Fx.BORDER));
        pill.addView(field, new LinearLayout.LayoutParams(0, MATCH, 1f));
        if (bgOut != null) bgOut[0] = bg;
        return pill;
    }

    /** Omnibox do Chrome: pílula lisa, ícone do site e só o domínio. */
    private LinearLayout omnibox(EditText field) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), 0, dp(10), 0);
        pill.setBackground(rounded(Fx.WHITE, 22, 0));

        omniIcon = new OmniIcon(this);
        pill.addView(omniIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        field.setBackground(null);
        field.setPadding(dp(10), 0, 0, 0);
        field.setTextColor(Fx.NAVY);
        field.setHintTextColor(Fx.HINT);
        pill.addView(field, new LinearLayout.LayoutParams(0, MATCH, 1f));
        return pill;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fx.SURFACE);
        root.setFitsSystemWindows(true);
        root.setClipChildren(false);

        // ---- barra do Chrome: omnibox + downloads + guias + menu
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), 0, dp(4), 0);
        bar.setBackgroundColor(Fx.TOP1);

        address = new EditText(this);
        address.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        address.setSingleLine(true);
        address.setHint("Pesquisar ou digitar endereço");
        address.setSelectAllOnFocus(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setOnEditorActionListener((v, actionId, event) -> {
            go(address.getText().toString());
            return true;
        });
        LinearLayout addrPill = omnibox(address);
        // toque na barra: abre a barra de endereço expandida (como no Chrome)
        address.setFocusable(false);
        address.setFocusableInTouchMode(false);
        address.setCursorVisible(false);
        address.setOnClickListener(v -> openAddressBar());
        addrPill.setOnClickListener(v -> openAddressBar());

        Glyph btnDl = new Glyph(this, Glyph.DOWNLOAD, Fx.NAVY, 24);
        ripple(btnDl);
        btnDl.setOnClickListener(v -> DownloadsUi.show(this));

        // botão de guias: quadrado com o número de guias abertas
        FrameLayout tabBtn = new FrameLayout(this);
        ripple(tabBtn);
        tabBtn.setClickable(true);
        tabBtn.setContentDescription("Alternar guias");
        tabCount = new TextView(this);
        tabCount.setGravity(Gravity.CENTER);
        tabCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tabCount.setTypeface(Typeface.DEFAULT_BOLD);
        tabCount.setTextColor(Fx.NAVY);
        GradientDrawable sq = new GradientDrawable();
        sq.setColor(Color.TRANSPARENT);
        sq.setCornerRadius(dp(5));
        sq.setStroke(dp(2), Fx.NAVY);
        tabCount.setBackground(sq);
        tabBtn.addView(tabCount, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        tabBtn.setOnClickListener(v -> showTabSwitcher());

        Glyph btnMenu = new Glyph(this, Glyph.DOTS, Fx.NAVY, 24);
        ripple(btnMenu);
        btnMenu.setOnClickListener(this::showMenu);

        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, dp(44), 1f);
        ap.setMargins(0, 0, dp(4), 0);
        bar.addView(addrPill, ap);
        bar.addView(btnDl, flatLp());
        bar.addView(tabBtn, flatLp());
        bar.addView(btnMenu, flatLp());
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, dp(56)));

        // ---- localizar na página (aparece sob a barra)
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setPadding(dp(12), 0, dp(4), 0);
        findBar.setBackgroundColor(Fx.TOP1);
        findBar.setVisibility(View.GONE);

        findInput = new EditText(this);
        findInput.setHint("Localizar na página");
        findInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        findInput.setSingleLine(true);
        findInput.setTextColor(Fx.NAVY);
        findInput.setHintTextColor(Fx.HINT);
        findInput.setBackground(rounded(Fx.WHITE, 20, 0));
        findInput.setPadding(dp(16), 0, dp(16), 0);
        findInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        findInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                if (cur < 0 || cur >= tabs.size()) return;
                Tab t = curTab();
                if (t.home) return;
                String q = e.toString();
                if (q.isEmpty()) {
                    t.web.clearMatches();
                    findCounter.setText("");
                } else {
                    t.web.findAllAsync(q);
                }
            }
        });
        findInput.setOnEditorActionListener((v, id, ev) -> {
            findStep(true);
            return true;
        });
        findBar.addView(findInput, new LinearLayout.LayoutParams(0, dp(40), 1f));

        findCounter = new TextView(this);
        findCounter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        findCounter.setTextColor(Fx.MUTED);
        findCounter.setPadding(dp(10), 0, dp(6), 0);
        findBar.addView(findCounter, new LinearLayout.LayoutParams(WRAP, WRAP));

        Glyph findUp = new Glyph(this, Glyph.BACK, Fx.NAVY, 20);
        findUp.setRotation(90f);
        findUp.setOnClickListener(v -> findStep(false));
        findBar.addView(findUp, new LinearLayout.LayoutParams(dp(40), dp(40)));
        Glyph findDown = new Glyph(this, Glyph.FWD, Fx.NAVY, 20);
        findDown.setRotation(90f);
        findDown.setOnClickListener(v -> findStep(true));
        findBar.addView(findDown, new LinearLayout.LayoutParams(dp(40), dp(40)));
        Glyph findClose = new Glyph(this, Glyph.CLOSE, Fx.NAVY, 20);
        findClose.setOnClickListener(v -> hideFindBar());
        findBar.addView(findClose, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(findBar, new LinearLayout.LayoutParams(MATCH, dp(48)));

        // ---- progresso
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(accentColor()));
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(MATCH, dp(3)));

        // ---- conteúdo: páginas + tela inicial
        FrameLayout content = new FrameLayout(this);
        webContainer = new FrameLayout(this);
        content.addView(webContainer, new FrameLayout.LayoutParams(MATCH, MATCH));
        buildHome();
        content.addView(homeView, new FrameLayout.LayoutParams(MATCH, MATCH));

        // avatar da conta no canto da página inicial (como no Chrome)
        accountButton = new TextView(this);
        accountButton.setGravity(Gravity.CENTER);
        accountButton.setTypeface(Typeface.DEFAULT_BOLD);
        accountButton.setOnClickListener(v -> GoogleAccountUi.show(this, this::refreshAccountButton));
        FrameLayout.LayoutParams accountLp = new FrameLayout.LayoutParams(WRAP, dp(36),
                Gravity.TOP | Gravity.END);
        accountLp.setMargins(0, dp(10), dp(14), 0);
        content.addView(accountButton, accountLp);
        refreshAccountButton();

        pullIndicator = roundButton(Glyph.RELOAD, Fx.ACCENT, null);
        pullIndicator.setClickable(false);
        pullIndicator.setAlpha(0f);
        pullIndicator.setTranslationY(-dp(48));
        content.addView(pullIndicator, new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        setContentView(root);
    }

    private void refreshAccountButton() {
        if (accountButton == null) return;
        SharedPreferences sp = getSharedPreferences("arbeon", MODE_PRIVATE);
        String name = sp.getString("google_name", "");
        String email = sp.getString("google_email", "");
        String value = !name.isEmpty() ? name : email;
        accountButton.setMinWidth(dp(36));
        if (value.isEmpty()) {
            accountButton.setText("Entrar");
            accountButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            accountButton.setTextColor(Fx.NAVY);
            accountButton.setBackground(rounded(Fx.WHITE, 50, 0));
            accountButton.setPadding(dp(14), 0, dp(14), 0);
            accountButton.setContentDescription("Fazer login com Google");
        } else {
            accountButton.setText(value.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
            accountButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            accountButton.setTextColor(0xFFFFFFFF);
            accountButton.setBackground(rounded(accentColor(), 50, 0));
            accountButton.setPadding(0, 0, 0, 0);
            accountButton.setContentDescription("Conta Google: " + value);
        }
    }

    private void buildHome() {
        homeView = new ScrollView(this);
        homeView.setFillViewport(true);
        homeView.setBackgroundColor(0xFFE9E8EE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(56), dp(20), dp(28));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // Logotipo Google tipográfico, sem imagem antiga do Arbeon.
        LinearLayout logoRow = new LinearLayout(this);
        logoRow.setGravity(Gravity.CENTER);
        String[] letters = {"G","o","o","g","l","e"};
        int[] google = {0xFF4285F4,0xFFEA4335,0xFFFBBC05,0xFF4285F4,0xFF34A853,0xFFEA4335};
        for (int i=0;i<letters.length;i++) {
            TextView ch = new TextView(this);
            ch.setText(letters[i]);
            ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46);
            ch.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            ch.setTextColor(google[i]);
            logoRow.addView(ch, new LinearLayout.LayoutParams(WRAP, WRAP));
        }
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        logoLp.bottomMargin = dp(30);
        col.addView(logoRow, logoLp);

        homeSearch = new EditText(this);
        homeSearch.setHint("Pesquise no Google...");
        homeSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        homeSearch.setSingleLine(true);
        homeSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        // A busca da página inicial abre o mesmo painel expandido do Chrome,
        // em vez de deixar o teclado cobrir a tela inicial.
        homeSearch.setFocusable(false);
        homeSearch.setFocusableInTouchMode(false);
        homeSearch.setCursorVisible(false);
        homeSearch.setOnClickListener(v -> openAddressBar());
        LinearLayout search = searchPill(homeSearch, 56, null);
        search.setBackground(rounded(0xFFFFFFFF, 32, 0));
        search.setElevation(dp(1));
        search.setClickable(true);
        search.setOnClickListener(v -> openAddressBar());
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(MATCH, dp(56));
        col.addView(search, searchLp);

        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.setGravity(Gravity.CENTER);
        modes.setPadding(0, dp(16), 0, dp(28));
        TextView ai = homeMode("✦   Modo IA");
        TextView incognito = homeMode("♧   Modo anônimo");
        modes.addView(ai, new LinearLayout.LayoutParams(0, dp(48), 1f));
        LinearLayout.LayoutParams incLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        incLp.leftMargin = dp(10);
        modes.addView(incognito, incLp);
        ai.setOnClickListener(v -> go("https://www.google.com/search?udm=50"));
        incognito.setOnClickListener(v -> newTab("about:blank"));
        col.addView(modes);

        // Sites mais visitados: preenchidos automaticamente pelo histórico de navegação.
        TextView mostVisitedTitle = new TextView(this);
        mostVisitedTitle.setText("Mais visitados");
        mostVisitedTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        mostVisitedTitle.setTextColor(0xFF4A4B55);
        mostVisitedTitle.setPadding(dp(6), 0, 0, dp(8));
        col.addView(mostVisitedTitle);

        HorizontalScrollView mostVisitedScroll = new HorizontalScrollView(this);
        mostVisitedScroll.setHorizontalScrollBarEnabled(false);
        homeMostVisited = new LinearLayout(this);
        homeMostVisited.setOrientation(LinearLayout.HORIZONTAL);
        homeMostVisited.setPadding(dp(8), dp(10), dp(8), dp(14));
        homeMostVisited.setBackground(rounded(0xFFF9F8FC, 28, 0));
        mostVisitedScroll.addView(homeMostVisited);
        LinearLayout.LayoutParams mostVisitedLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        mostVisitedLp.bottomMargin = dp(22);
        col.addView(mostVisitedScroll, mostVisitedLp);

        homeBmLabel = new TextView(this);
        homeBmLabel.setText("Favoritos");
        homeBmLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        homeBmLabel.setTextColor(0xFF4A4B55);
        LinearLayout.LayoutParams bmLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        bmLp.topMargin = dp(8);
        col.addView(homeBmLabel, bmLp);

        homeGrid = new GridLayout(this);
        homeGrid.setColumnCount(4);
        homeGrid.setClipChildren(false);
        col.addView(homeGrid, new LinearLayout.LayoutParams(MATCH, WRAP));

        homeView.addView(col, new FrameLayout.LayoutParams(MATCH, WRAP));
    }

    private TextView homeMode(String label) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTextColor(0xFF202124);
        v.setBackground(rounded(0xFFD9DCE8, 28, 0));
        return v;
    }

    private void refreshHome() {
        refreshMostVisited();
        homeGrid.removeAllViews();
        JSONArray a = loadBookmarks();
        homeBmLabel.setVisibility(a.length() == 0 ? View.GONE : View.VISIBLE);
        int max = Math.min(a.length(), 8);
        for (int i = 0; i < max; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            final String url = o.optString("url");
            String title = o.optString("title");
            if (TextUtils.isEmpty(title)) title = Uri.parse(url).getHost();
            if (TextUtils.isEmpty(title)) title = url;

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setClipChildren(false);

            TextView circle = new TextView(this);
            circle.setText(title.substring(0, 1).toUpperCase());
            circle.setGravity(Gravity.CENTER);
            circle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            circle.setTypeface(Typeface.DEFAULT_BOLD);
            circle.setTextColor(Fx.ACCENT);
            circle.setBackground(Fx.button(this, true));
            Fx.glow(circle, 4);
            item.addView(circle, new LinearLayout.LayoutParams(dp(52), dp(52)));

            TextView label = new TextView(this);
            label.setText(title);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(Fx.TEXT2);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
            llp.topMargin = dp(8);
            item.addView(label, llp);

            item.setOnClickListener(v -> go(url));

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            glp.width = 0;
            glp.setMargins(dp(4), dp(12), dp(4), dp(4));
            homeGrid.addView(item, glp);
        }
    }

    private void refreshMostVisited() {
        if (homeMostVisited == null) return;
        homeMostVisited.removeAllViews();

        HashMap<String, JSONObject> grouped = new HashMap<>();
        JSONArray history = HistoryStore.list(this);
        for (int i = 0; i < history.length(); i++) {
            JSONObject entry = history.optJSONObject(i);
            if (entry == null) continue;
            String url = entry.optString("u", "");
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || host.isEmpty()
                    || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) continue;
            host = host.toLowerCase(java.util.Locale.ROOT);
            try {
                JSONObject site = grouped.get(host);
                if (site == null) {
                    site = new JSONObject();
                    site.put("host", host);
                    site.put("title", entry.optString("t", host));
                    site.put("url", url);
                    site.put("count", 1);
                    site.put("last", entry.optLong("ts", 0));
                    grouped.put(host, site);
                } else {
                    site.put("count", site.optInt("count", 0) + 1);
                    if (entry.optLong("ts", 0) > site.optLong("last", 0)) {
                        site.put("title", entry.optString("t", host));
                        site.put("url", url);
                        site.put("last", entry.optLong("ts", 0));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        ArrayList<JSONObject> sites = new ArrayList<>(grouped.values());
        Collections.sort(sites, (a, b) -> {
            int byCount = Integer.compare(b.optInt("count", 0), a.optInt("count", 0));
            return byCount != 0 ? byCount : Long.compare(b.optLong("last", 0), a.optLong("last", 0));
        });

        int limit = Math.min(sites.size(), 8);
        if (limit == 0) {
            TextView empty = new TextView(this);
            empty.setText("Os sites que você visitar aparecerão aqui.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setTextColor(0xFF777780);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(14), dp(12), dp(14));
            homeMostVisited.addView(empty);
            return;
        }

        for (int i = 0; i < limit; i++) {
            JSONObject site = sites.get(i);
            String host = site.optString("host", "");
            String title = site.optString("title", host);
            String url = site.optString("url", "");
            if (title.isEmpty() || title.equals(url)) title = host;
            final String target = url;

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            TextView mark = new TextView(this);
            String initial = host.replaceFirst("^www\\.", "");
            mark.setText(initial.isEmpty() ? "•" : initial.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
            mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            mark.setTypeface(Typeface.DEFAULT_BOLD);
            mark.setTextColor(0xFF303038);
            mark.setGravity(Gravity.CENTER);
            mark.setBackground(rounded(0xFFECEBF1, 50, 0));
            item.addView(mark, new LinearLayout.LayoutParams(dp(52), dp(52)));

            TextView label = new TextView(this);
            label.setText(host.replaceFirst("^www\\.", ""));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(0xFF303038);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(dp(82), WRAP);
            labelLp.topMargin = dp(8);
            item.addView(label, labelLp);
            item.setOnClickListener(v -> go(target));

            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(WRAP, WRAP);
            itemLp.setMargins(dp(5), 0, dp(5), 0);
            homeMostVisited.addView(item, itemLp);
        }
    }

    // ------------------------------------------------------------------ guias

    private Tab curTab() {
        return tabs.get(cur);
    }

    private boolean isCur(Tab t) {
        return cur >= 0 && cur < tabs.size() && tabs.get(cur) == t;
    }

    private void newTab(String url) {
        if (cur >= 0 && cur < tabs.size()) captureThumb(tabs.get(cur));
        Tab t = new Tab();
        t.web = createWebView(t);
        tabs.add(t);
        cur = tabs.size() - 1;
        if (url != null && !url.isEmpty()) {
            t.home = false;
            t.url = url;
            t.title = url;
            show(t);
            t.web.loadUrl(url);
        } else {
            show(t);
        }
        renderTabs();
    }

    private void select(int i) {
        if (cur >= 0 && cur < tabs.size() && cur != i) captureThumb(tabs.get(cur));
        cur = i;
        show(tabs.get(i));
        renderTabs();
    }

    private void closeTab(Tab t) {
        int i = tabs.indexOf(t);
        if (i < 0) return;
        webContainer.removeView(t.web);
        t.web.destroy();
        t.thumb = null;
        t.icon = null;
        tabs.remove(i);
        if (tabs.isEmpty()) {
            cur = -1;
            newTab(null);
            return;
        }
        if (cur > i) cur--;
        if (cur >= tabs.size()) cur = tabs.size() - 1;
        select(cur);
    }

    private String titleOf(Tab t) {
        if (t.home) return "Nova guia";
        return TextUtils.isEmpty(t.title) ? t.url : t.title;
    }

    /** Atualiza o número no botão de guias (":D" acima de 99, como no Chrome). */
    private void renderTabs() {
        if (tabCount == null) return;
        tabCount.setText(tabs.size() > 99 ? ":D" : String.valueOf(tabs.size()));
    }

    private void show(Tab t) {
        if (findBar != null && findBar.getVisibility() == View.VISIBLE) hideFindBar();
        webContainer.removeAllViews();
        if (t.home) {
            webContainer.setVisibility(View.GONE);
            homeView.setVisibility(View.VISIBLE);
            refreshHome();
            address.setText("");
            omniIcon.setMode(OmniIcon.SEARCH);
            accountButton.setVisibility(View.VISIBLE);
            progress.setVisibility(View.GONE);
        } else {
            homeView.setVisibility(View.GONE);
            webContainer.setVisibility(View.VISIBLE);
            webContainer.addView(t.web, new FrameLayout.LayoutParams(MATCH, MATCH));
            address.setText(display(t.url));
            omniIcon.setMode(modeFor(t.url));
            accountButton.setVisibility(View.GONE);
        }
        address.clearFocus();
    }

    /** Texto mostrado na omnibox: só o domínio, ou a pesquisa quando for resultado do Google. */
    private String display(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri u = Uri.parse(url);
            String sch = u.getScheme();
            String host = u.getHost();
            if (host != null && ("http".equalsIgnoreCase(sch) || "https".equalsIgnoreCase(sch))) {
                if (host.contains("google.") && "/search".equals(u.getPath())) {
                    String q = u.getQueryParameter("q");
                    if (q != null && !q.isEmpty()) return q;
                }
                if (host.startsWith("www.")) host = host.substring(4);
                return host;
            }
        } catch (Exception ignored) {
        }
        return url;
    }

    private int modeFor(String url) {
        if (url != null && url.startsWith("http://")) return OmniIcon.WARN;
        return OmniIcon.SECURE;
    }

    // ---- seletor de guias (grade de cartões, como no Chrome do celular)

    private int cardW() {
        return (getResources().getDisplayMetrics().widthPixels - dp(24)) / 2;
    }

    private int thumbW() {
        return cardW() - dp(6);
    }

    private int thumbH() {
        return (int) (thumbW() * 1.1f);
    }

    /** Tira uma miniatura da página aberta para mostrar no cartão da guia. */
    private void captureThumb(Tab t) {
        try {
            if (t == null || t.home || t.web == null || t.web.getParent() == null) return;
            int vw = t.web.getWidth();
            int vh = t.web.getHeight();
            if (vw <= 0 || vh <= 0) return;
            Bitmap b = Bitmap.createBitmap(thumbW(), thumbH(), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(Color.WHITE);
            float sc = thumbW() / (float) vw;
            c.scale(sc, sc);
            t.web.draw(c);
            t.thumb = b;
        } catch (Throwable ignored) {
        }
    }

    private void showTabSwitcher() {
        if (cur >= 0 && cur < tabs.size()) captureThumb(curTab());
        final Dialog d = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Fx.SURFACE);
        col.setFitsSystemWindows(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), 0, dp(8), 0);
        top.setBackgroundColor(Fx.TOP1);

        Glyph backBtn = new Glyph(this, Glyph.BACK, Fx.NAVY, 24);
        ripple(backBtn);
        backBtn.setOnClickListener(v -> d.dismiss());
        top.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        final TextView title = new TextView(this);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTextColor(Fx.NAVY);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setPadding(dp(8), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));

        Glyph plusBtn = new Glyph(this, Glyph.PLUS, Fx.NAVY, 24);
        ripple(plusBtn);
        plusBtn.setOnClickListener(v -> {
            d.dismiss();
            newTab(null);
        });
        top.addView(plusBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        col.addView(top, new LinearLayout.LayoutParams(MATCH, dp(56)));

        ScrollView sv = new ScrollView(this);
        final GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        grid.setPadding(dp(4), dp(8), dp(4), dp(16));
        sv.addView(grid, new FrameLayout.LayoutParams(MATCH, WRAP));
        col.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        fillSwitcher(d, grid, title);
        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Fx.SURFACE));
            w.setLayout(MATCH, MATCH);
            try {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(Fx.TOP1);
                w.setNavigationBarColor(Fx.SURFACE);
                if (!Fx.dark) {
                    int f = w.getDecorView().getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    w.getDecorView().setSystemUiVisibility(f);
                }
            } catch (Exception ignored) {
            }
        }
        d.show();
    }

    private void fillSwitcher(final Dialog d, final GridLayout grid, final TextView title) {
        grid.removeAllViews();
        title.setText(tabs.size() == 1 ? "1 guia" : tabs.size() + " guias");
        for (int i = 0; i < tabs.size(); i++) {
            final Tab t = tabs.get(i);
            final int idx = i;
            boolean sel = (i == cur);

            // moldura: azul e grossa na guia atual
            FrameLayout wrap = new FrameLayout(this);
            GradientDrawable ring = new GradientDrawable();
            ring.setColor(Color.TRANSPARENT);
            ring.setCornerRadius(dp(18));
            ring.setStroke(dp(sel ? 3 : 1), sel ? accentColor() : Fx.BORDER);
            wrap.setBackground(ring);
            wrap.setPadding(dp(3), dp(3), dp(3), dp(3));

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(rounded(Fx.WHITE, 15, 0));
            card.setClipToOutline(true);

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(dp(10), 0, dp(2), 0);

            View icon;
            if (t.home) {
                Glyph g = new Glyph(this, Glyph.GLOBE, Fx.MUTED, 16);
                g.setClickable(false);
                icon = g;
            } else if (t.icon != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(t.icon);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon = iv;
            } else {
                String s = titleOf(t);
                TextView tv = new TextView(this);
                tv.setText(s.isEmpty() ? "•" : s.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
                tv.setGravity(Gravity.CENTER);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextColor(Fx.NAVY);
                tv.setBackground(rounded(Fx.FACE, 50, 0));
                icon = tv;
            }
            head.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));

            TextView name = new TextView(this);
            name.setText(titleOf(t));
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            name.setTextColor(Fx.NAVY);
            name.setPadding(dp(8), 0, dp(4), 0);
            head.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1f));

            Glyph close = new Glyph(this, Glyph.CLOSE, Fx.MUTED, 16);
            close.setOnClickListener(v -> {
                closeTab(t);
                fillSwitcher(d, grid, title);
            });
            head.addView(close, new LinearLayout.LayoutParams(dp(34), dp(34)));
            card.addView(head, new LinearLayout.LayoutParams(MATCH, dp(38)));

            FrameLayout body = new FrameLayout(this);
            body.setBackgroundColor(Fx.CARD2);
            if (!t.home && t.thumb != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(t.thumb);
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                body.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
            } else {
                Glyph g = new Glyph(this, Glyph.GLOBE, Fx.MUTED, 34);
                g.setClickable(false);
                body.addView(g, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));
            }
            card.addView(body, new LinearLayout.LayoutParams(MATCH, thumbH()));

            wrap.addView(card, new FrameLayout.LayoutParams(MATCH, WRAP));
            wrap.setOnClickListener(v -> {
                select(idx);
                d.dismiss();
            });

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = cardW();
            glp.height = WRAP;
            glp.setMargins(dp(4), dp(4), dp(4), dp(4));
            grid.addView(wrap, glp);
        }
    }

    // ---- localizar na página

    private void showFindBar() {
        Tab t = curTab();
        if (t.home) {
            toast("Abra uma página para localizar");
            return;
        }
        findBar.setVisibility(View.VISIBLE);
        findInput.setText("");
        findCounter.setText("");
        findInput.requestFocus();
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(findInput, 0);
    }

    private void hideFindBar() {
        findBar.setVisibility(View.GONE);
        for (Tab t : tabs) t.web.clearMatches();
        hideKeyboard();
    }

    private void findStep(boolean forward) {
        if (cur < 0 || cur >= tabs.size()) return;
        Tab t = curTab();
        if (!t.home) t.web.findNext(forward);
    }

    // ------------------------------------------------------------------ navegação

    private String toUrl(String input) {
        if (input == null) return null;
        String in = input.trim();
        if (in.isEmpty()) return null;
        if (in.startsWith("http://") || in.startsWith("https://")
                || in.startsWith("file://") || in.startsWith("about:")) {
            return in;
        }
        if (!in.contains(" ") && (in.contains(".") || in.startsWith("localhost"))) {
            return "https://" + in;
        }
        return GOOGLE_SEARCH + Uri.encode(in);
    }

    private void go(String input) {
        String u = toUrl(input);
        if (u == null) return;
        // texto que virou pesquisa no Google entra no histórico de buscas (até 25)
        if (u.startsWith(GOOGLE_SEARCH) && !input.trim().startsWith("http")) {
            SearchStore.add(this, input.trim());
        }
        hideKeyboard();
        Tab t = curTab();
        t.home = false;
        t.url = u;
        t.title = u;
        homeSearch.setText("");
        show(t);
        renderTabs();
        t.web.loadUrl(u);
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        View f = getCurrentFocus();
        if (im != null && f != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    /** Barra de endereço expandida em tela cheia (campo, página atual, copiado e histórico). */
    private void openAddressBar() {
        Tab t = curTab();
        final String u = t.home ? "" : t.url;
        String ti = t.home ? "" : t.title;
        AddressBar.show(this, u, ti, new AddressBar.Host() {
            @Override
            public void go(String input) {
                MainActivity.this.go(input);
            }

            @Override
            public void share() {
                sharePage();
            }
        });
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint("SetJavaScriptEnabled")
    private WebView createWebView(final Tab t) {
        WebView w = new WebView(Fx.dark ? new ContextThemeWrapper(this, R.style.ArbeonWebDark) : this);
        WebSettings s = w.getSettings();
        if (defaultUA == null) defaultUA = s.getUserAgentString();
        s.setDomStorageEnabled(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        applySettings(w);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(w, WebPrefs.thirdParty(this));

        w.setFindListener((active, total, done) -> {
            if (!isCur(t) || findCounter == null) return;
            findCounter.setText(total == 0 ? "0/0" : (active + 1) + "/" + total);
        });

        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (AdDns.blockNavigation(MainActivity.this, view, req)) return true;
                if (WebPrefs.httpsOnly(MainActivity.this) && u.startsWith("http://")) {
                    view.loadUrl("https://" + u.substring(7));
                    return true;
                }
                if (u.startsWith("http://") || u.startsWith("https://")
                        || u.startsWith("about:") || u.startsWith("file:")) {
                    return false;
                }
                if (u.startsWith("psns:")) {
                    psnsDownload(view, u);
                    return true;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                } catch (Exception e) {
                    externalFallback(view, u);
                }
                return true;
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                try {
                    if (!req.isForMainFrame() && AdBlock.enabled(MainActivity.this)
                            && AdBlock.isBlocked(req.getUrl().getHost())) {
                        AdBlock.blocked.incrementAndGet();
                        return new android.webkit.WebResourceResponse("text/plain", "utf-8",
                                new java.io.ByteArrayInputStream(new byte[0]));
                    }
                    android.webkit.WebResourceResponse dr = AdDns.intercept(MainActivity.this, req);
                    if (dr != null) return dr;
                } catch (Exception ignored) {
                }
                return super.shouldInterceptRequest(view, req);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                t.url = url;
                t.home = false;
                if (favicon != null) t.icon = favicon;
                if (isCur(t)) {
                    address.setText(display(url));
                    omniIcon.setMode(modeFor(url));
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                t.url = url;
                HistoryStore.add(MainActivity.this, view.getTitle(), url);
                if (isCur(t)) {
                    rememberUrl(url);
                    address.setText(display(url));
                    omniIcon.setMode(modeFor(url));
                }
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback cb) {
                SitePerms.geo(MainActivity.this, origin, cb);
            }

            @Override
            public void onPermissionRequest(android.webkit.PermissionRequest req) {
                SitePerms.media(MainActivity.this, req);
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, android.webkit.JsResult result) {
                new ArbeonDialog(MainActivity.this).setTitle("Esta p\u00e1gina diz").setMessage(message)
                        .setPositiveButton("OK", (dd, ww) -> result.confirm())
                        .setOnCancel(() -> result.confirm()).show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                new ArbeonDialog(MainActivity.this).setTitle("Esta p\u00e1gina diz").setMessage(message)
                        .setPositiveButton("OK", (dd, ww) -> result.confirm())
                        .setNegativeButton("Cancelar", (dd, ww) -> result.cancel())
                        .setOnCancel(() -> result.cancel()).show();
                return true;
            }

            @Override
            public void onProgressChanged(WebView view, int p) {
                if (!isCur(t)) return;
                progress.setProgress(p);
                progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                t.title = title;
            }

            @Override
            public void onReceivedIcon(WebView view, Bitmap icon) {
                t.icon = icon;
            }
        });

        w.setDownloadListener((url, ua, cd, mime, len) -> DownloadsUi.onDownloadRequested(MainActivity.this, url, ua, cd, mime, len, w.getUrl()));
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        attachPull(w, t);
        return w;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void applySettings(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(prefs.getBoolean("js", true));
        WebPrefs.apply(this, w);
        // sites seguem o tema escuro do app (sites com tema escuro próprio usam o deles)
        if (Build.VERSION.SDK_INT >= 33) {
            s.setAlgorithmicDarkeningAllowed(Fx.dark);
        } else if (Build.VERSION.SDK_INT >= 29) {
            s.setForceDark(Fx.dark ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF);
        }
        s.setUserAgentString(prefs.getBoolean("desktop", false) ? DESKTOP_UA : defaultUA);
    }

    // ------------------------------------------------------------------ favoritos

    private JSONArray loadBookmarks() {
        try {
            return new JSONArray(prefs.getString("bookmarks", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveBookmarks(JSONArray a) {
        prefs.edit().putString("bookmarks", a.toString()).apply();
    }

    private int bookmarkIndex(String url) {
        JSONArray a = loadBookmarks();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("url").equals(url)) return i;
        }
        return -1;
    }

    private void toggleBookmark() {
        Tab t = curTab();
        if (t.home || t.url.isEmpty()) {
            toast("Abra uma página para favoritar");
            return;
        }
        JSONArray a = loadBookmarks();
        int i = bookmarkIndex(t.url);
        if (i >= 0) {
            a.remove(i);
            toast("Favorito removido");
        } else {
            try {
                JSONObject o = new JSONObject();
                o.put("title", t.title);
                o.put("url", t.url);
                a.put(o);
                toast("Favorito adicionado");
            } catch (Exception ignored) {
            }
        }
        saveBookmarks(a);
    }

    private void showBookmarks() {
        BookmarksUi.show(this, prefs, new BookmarksUi.Host() {
            @Override
            public void open(String url) {
                go(url);
            }

            @Override
            public void openNewTab(String url) {
                newTab(url);
            }

            @Override
            public void changed() {
                if (curTab().home) refreshHome();
            }
        });
    }

    // ------------------------------------------------------------------ menu e configurações

    private void showMenu(View anchor) {
        showMenuV2();
    }

    private void showMenuV2() {
        final Tab t = curTab();
        boolean back = !t.home && t.web.canGoBack();
        boolean fwd = !t.home && t.web.canGoForward();
        boolean starred = !t.home && bookmarkIndex(t.url) >= 0;
        AppMenu.show(this, back, fwd, starred, prefs.getBoolean("desktop", false),
                AdBlock.enabled(this), new Runnable[]{
                () -> { if (!t.home && t.web.canGoBack()) t.web.goBack(); },
                () -> { if (!t.home && t.web.canGoForward()) t.web.goForward(); },
                this::toggleBookmark,
                () -> DownloadsUi.show(this),
                () -> { if (!t.home) t.web.reload(); },
                () -> newTab(null),
                this::confirmClear,
                this::showSettings,
                () -> DownloadsUi.show(this),
                this::showBookmarks,
                this::sharePage,
                this::showHistory,
                this::toggleDesktop,
                this::toggleAdblock,
                this::showDns,
                this::showFindBar});
    }

    /** Abre o site de origem de um download para renovar o link (usado por Atualizar link > Renovar no site). */
    void openForRenew(String url) {
        newTab(url);
    }

    private void showHistory() {
        HistoryUi.show(this, url -> go(url));
    }

    /** Liga/desliga o bloqueador de anúncios e recarrega a página. */
    private void toggleAdblock() {
        boolean on = !AdBlock.enabled(this);
        AdBlock.setEnabled(this, on);
        Tab c = curTab();
        if (!c.home) c.web.reload();
        toast(on ? "Bloqueador de anúncios ativado" : "Bloqueador de anúncios desativado");
    }

    private void showDns() {
        DnsUi.show(this, () -> {
            Tab c = curTab();
            if (!c.home) c.web.reload();
        });
    }

    /** Liga/desliga o modo computador (site para PC) e recarrega a página. */
    private void toggleDesktop() {
        boolean on = !prefs.getBoolean("desktop", false);
        prefs.edit().putBoolean("desktop", on).apply();
        for (Tab t : tabs) applySettings(t.web);
        Tab c = curTab();
        if (!c.home) c.web.reload();
        toast(on ? "Versão para computador ativada" : "Versão para computador desativada");
    }

    private void confirmClear() {
        new ArbeonDialog(this)
                .setTitle("Excluir dados de navegação?")
                .setMessage("Cookies, cache, histórico e dados de sites serão apagados.")
                .setPositiveButton("Excluir", (d, w) -> clearData())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void sharePage() {
        Tab t = curTab();
        if (t.home || t.url.isEmpty()) {
            toast("Abra uma página para compartilhar");
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, t.url);
        startActivity(Intent.createChooser(i, "Compartilhar"));
    }

    private void showSettings() {
        SettingsDialog.show(this, prefs.getBoolean("js", true), prefs.getBoolean("desktop", false),
                (js, desktop) -> {
                    prefs.edit().putBoolean("js", js).putBoolean("desktop", desktop).apply();
                    for (Tab t : tabs) applySettings(t.web);
                    Tab c = curTab();
                    if (!c.home) c.web.reload();
                    toast("Configurações salvas");
                }, this::clearData);
    }

    private void clearData() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
        HistoryStore.clear(this);
        SearchStore.clear(this);
        prefs.edit().remove("last_url").apply();
        for (Tab t : tabs) {
            t.web.clearCache(true);
            t.web.clearHistory();
            t.web.clearFormData();
            t.thumb = null;
        }
        toast("Dados de navegação apagados");
    }

    /**
     * Botão "Open In Vita" (psns:browse?product=...) do NoPayStation: nenhum app do celular abre esse
     * esquema, então procura na própria linha da página o link de download do PKG e baixa por aqui.
     */
    private void psnsDownload(final WebView view, final String u) {
        String pid = "";
        try {
            pid = Uri.parse(u).getQueryParameter("product");
        } catch (Exception ignored) {
        }
        if (pid == null) pid = "";
        String js = "(function(pid){try{"
                + "var as=document.querySelectorAll('a[href]'),a=null,i;"
                + "for(i=0;i<as.length;i++){var h=as[i].getAttribute('href')||'';"
                + "if(h.indexOf('psns:')===0&&(!pid||h.indexOf(pid)>=0)){a=as[i];break;}}"
                + "var re=/https?:\\/\\/[^\"'\\s<>\\\\]+?\\.pkg[^\"'\\s<>\\\\]*/i;"
                + "var n=a,k;"
                + "for(k=0;k<8&&n;k++){n=n.parentElement;if(!n)break;"
                + "var l=n.querySelectorAll('a[href]'),j;"
                + "for(j=0;j<l.length;j++){var x=l[j].href||'';"
                + "if(/^https?:/i.test(x)&&(/\\.pkg(\\?|$)/i.test(x)||/playstation\\.net/i.test(x)))return x;}"
                + "var m=re.exec(n.outerHTML);if(m)return m[0];}"
                + "return '';}catch(e){return '';}})(" + org.json.JSONObject.quote(pid) + ")";
        try {
            view.evaluateJavascript(js, value -> {
                String found = "";
                try {
                    if (value != null && !value.equals("null")) {
                        found = new JSONArray("[" + value + "]").getString(0);
                    }
                } catch (Exception ignored) {
                }
                if (found.startsWith("http://") || found.startsWith("https://")) {
                    DownloadsUi.onDownloadRequested(MainActivity.this, found,
                            view.getSettings().getUserAgentString(), null, null, -1, view.getUrl());
                } else {
                    psnsFromList(view, u);
                }
            });
        } catch (Exception e) {
            psnsFromList(view, u);
        }
    }

    /** Plano B: procura o Content ID nas listas TSV públicas do NoPayStation e baixa o PKG direto. */
    private void psnsFromList(final WebView view, final String u) {
        String q = null;
        try {
            q = Uri.parse(u).getQueryParameter("product");
        } catch (Exception ignored) {
        }
        final String pid = q == null ? "" : q.trim();
        if (pid.isEmpty()) {
            externalFallback(view, u);
            return;
        }
        toast("Procurando o download…");
        final String ua = view.getSettings().getUserAgentString();
        final String page = view.getUrl();
        new Thread(() -> {
            String[] lists = {"PSV_GAMES", "PSV_DLCS", "PSV_DEMOS", "PSV_THEMES", "PSM_GAMES",
                    "PSX_GAMES", "PSP_GAMES", "PSP_DLCS"};
            String pkg = null, zrif = null;
            final StringBuilder log = new StringBuilder();
            for (String name : lists) {
                String[] r = findInList("https://nopaystation.com/tsv/" + name + ".tsv", pid, ua, log);
                if (r == null) continue;
                pkg = r[0];
                zrif = r[1];
                break;
            }
            final String fPkg = pkg, fZrif = zrif;
            runOnUiThread(() -> {
                if (fPkg != null && (fPkg.startsWith("http://") || fPkg.startsWith("https://"))) {
                    if (fZrif != null && fZrif.length() > 20 && !fZrif.equalsIgnoreCase("MISSING")
                            && !fZrif.equalsIgnoreCase("NOT REQUIRED")) {
                        try {
                            android.content.ClipboardManager cm =
                                    (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("zRIF", fZrif));
                        } catch (Exception ignored) {
                        }
                    }
                    DownloadsUi.onDownloadRequested(MainActivity.this, fPkg, ua, null, null, -1, page);
                } else if (fPkg != null) {
                    toast("Este item não tem link de download (" + fPkg + ")");
                } else {
                    psnsFailed(u, pid, log.toString());
                }
            });
        }).start();
    }

    private void psnsFailed(final String u, String pid, String log) {
        new ArbeonDialog(this)
                .setTitle("Download não encontrado")
                .setMessage("Não achei o link do PKG de " + pid + " nem na página nem nas listas do NoPayStation.\n\n"
                        + "Detalhes (v2):\n" + (log.isEmpty() ? "ID não existe nas listas consultadas." : log))
                .setPositiveButton("Copiar detalhes", (d, w) -> {
                    try {
                        android.content.ClipboardManager cm =
                                (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("psns", u + "\n" + log));
                        toast("Copiado");
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /** Lê um TSV do NoPayStation sem guardar tudo na memória; devolve {link do PKG, zRIF} ou null. */
    private static String[] findInList(String url, String pid, String ua, StringBuilder log) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", ua);
            int code = c.getResponseCode();
            if (code != 200) {
                log.append(url.substring(url.lastIndexOf('/') + 1)).append(": HTTP ").append(code).append('\n');
                return null;
            }
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(c.getInputStream(), "UTF-8"));
            String head = br.readLine();
            if (head == null) return null;
            if (head.startsWith("\uFEFF")) head = head.substring(1);
            String[] cols = head.split("\t", -1);
            int iId = -1, iPkg = -1, iZ = -1;
            for (int i = 0; i < cols.length; i++) {
                String n = cols[i].trim().toLowerCase(java.util.Locale.ROOT);
                if (n.contains("content") && iId < 0) iId = i;
                else if (n.contains("pkg") && iPkg < 0) iPkg = i;
                else if (n.contains("zrif") && iZ < 0) iZ = i;
            }
            if (iPkg < 0) {
                log.append(url.substring(url.lastIndexOf('/') + 1)).append(": colunas ")
                        .append(head.length() > 120 ? head.substring(0, 120) : head).append('\n');
                return null;
            }
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.contains(pid)) continue;
                String[] f = line.split("\t", -1);
                if (iId >= 0 && iId < f.length && !f[iId].trim().equalsIgnoreCase(pid)) continue;
                if (iPkg >= f.length) continue;
                return new String[]{f[iPkg].trim(), iZ >= 0 && iZ < f.length ? f[iZ].trim() : ""};
            }
        } catch (Exception e) {
            log.append(url.substring(url.lastIndexOf('/') + 1)).append(": ").append(e).append('\n');
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    /** Link com esquema próprio que nenhum app abre: tenta intent:, usa a página de reserva ou mostra o link. */
    private void externalFallback(WebView view, final String u) {
        try {
            if (u.startsWith("intent:")) {
                Intent it = Intent.parseUri(u, Intent.URI_INTENT_SCHEME);
                it.addCategory(Intent.CATEGORY_BROWSABLE);
                it.setComponent(null);
                it.setSelector(null);
                try {
                    startActivity(it);
                    return;
                } catch (Exception ignored) {
                }
                String fb = it.getStringExtra("browser_fallback_url");
                if (fb != null && (fb.startsWith("http://") || fb.startsWith("https://"))) {
                    view.loadUrl(fb);
                    return;
                }
                String pkg = it.getPackage();
                if (pkg != null) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)));
                        return;
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }
        String scheme = "";
        try {
            scheme = Uri.parse(u).getScheme();
        } catch (Exception ignored) {
        }
        String shown = u.length() > 300 ? u.substring(0, 300) + "\u2026" : u;
        new ArbeonDialog(this)
                .setTitle("Nenhum app abre este link")
                .setMessage("O site tentou abrir um link do tipo \"" + scheme
                        + ":\", mas nenhum app instalado sabe abrir.\n\n" + shown)
                .setPositiveButton("Copiar link", (d, w) -> {
                    try {
                        android.content.ClipboardManager cm =
                                (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("link", u));
                        toast("Link copiado");
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void toast(String s) {
        ArbeonUi.toast(this, s);
    }

    // ---- puxar para atualizar

    private void movePull(float dist) {
        float ty = Math.min(dist * 0.5f, dp(80)) - dp(48);
        pullIndicator.animate().cancel();
        pullIndicator.setAlpha(Math.min(1f, dist / dp(40)));
        pullIndicator.setTranslationY(ty);
        pullIndicator.setRotation(dist * 1.5f);
        float sc = dist >= dp(130) ? 1.15f : 1f;
        pullIndicator.setScaleX(sc);
        pullIndicator.setScaleY(sc);
    }

    private void hidePull() {
        pullIndicator.animate().alpha(0f).translationY(-dp(48)).scaleX(1f).scaleY(1f)
                .setDuration(200)
                .withEndAction(() -> pullIndicator.setRotation(0f)).start();
    }

    private void endPull(boolean trigger) {
        if (pullIndicator == null) return;
        if (trigger) {
            Tab t = curTab();
            if (!t.home) t.web.reload();
            pullIndicator.animate().translationY(dp(24)).alpha(1f).rotationBy(360f)
                    .setDuration(600).withEndAction(this::hidePull).start();
        } else {
            hidePull();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void attachPull(final WebView w, final Tab t) {
        w.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pullStartY = e.getY();
                    pullArmed = isCur(t) && w.getScrollY() == 0;
                    pullDist = 0f;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!pullArmed) break;
                    if (e.getPointerCount() > 1 || w.getScrollY() > 0) {
                        pullArmed = false;
                        pullDist = 0f;
                        endPull(false);
                        break;
                    }
                    pullDist = Math.max(0f, e.getY() - pullStartY - dp(12));
                    movePull(pullDist);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (pullArmed && pullDist > 0f) {
                        endPull(e.getActionMasked() == MotionEvent.ACTION_UP && pullDist >= dp(130));
                    }
                    pullArmed = false;
                    pullDist = 0f;
                    break;
                default:
                    break;
            }
            return false;
        });
    }
}
