package com.arbeon.browser;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Menu simples, inspirado no menu do Chrome. */
final class AppMenu {
    static final int BACK = 0, FWD = 1, STAR = 2, DOWNLOAD = 3, RELOAD = 4,
            NEW_TAB = 5, CLEAR = 6, SETTINGS = 7, TRANSFERS = 8, BOOKMARKS = 9, SHARE = 10,
            HISTORY = 11, DESKTOP = 12, ADBLOCK = 13, DNS = 14, FIND = 15;

    private AppMenu() {}
    private static int dp(Activity a, int v) { return Fx.dp(a, v); }

    private static GradientDrawable shape(Activity a, int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(a, radius));
        return g;
    }

    private static Glyph round(Activity a, int type, boolean enabled, boolean on) {
        Glyph g = new Glyph(a, type, enabled ? 0xFF202124 : 0xFF9AA0A6, 22);
        g.setOn(on);
        g.setBackground(shape(a, 0xFFF0EFF4, 50));
        return g;
    }

    static void show(final Activity a, boolean canBack, boolean canFwd, boolean starred,
                     boolean desktopOn, boolean adOn, final Runnable[] act) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout wrap = new FrameLayout(a);
        wrap.setPadding(dp(a, 8), dp(a, 4), dp(a, 8), dp(a, 10));
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(a, 12), dp(a, 12), dp(a, 12), dp(a, 10));
        panel.setBackground(shape(a, 0xFFF9F8FC, 28));
        panel.setElevation(dp(a, 8));
        wrap.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER);
        int[] types = {Glyph.BACK, Glyph.FWD, Glyph.STAR, Glyph.DOWNLOAD, Glyph.RELOAD};
        boolean[] enabled = {canBack, canFwd, true, true, true};
        for (int i=0;i<types.length;i++) {
            final int idx=i;
            FrameLayout cell = new FrameLayout(a);
            Glyph g = round(a, types[i], enabled[i], i == STAR && starred);
            if (enabled[i]) g.setOnClickListener(v -> {
                d.dismiss();
                if (act[idx] != null) act[idx].run();
            });
            cell.addView(g, new FrameLayout.LayoutParams(dp(a, 46), dp(a, 46), Gravity.CENTER));
            top.addView(cell, new LinearLayout.LayoutParams(0, dp(a, 54), 1f));
        }
        panel.addView(top);
        panel.addView(divider(a));

        item(a,d,panel,Glyph.PLUSBOX,"Nova guia",act,NEW_TAB);
        item(a,d,panel,Glyph.HISTORY,"Histórico",act,HISTORY);
        item(a,d,panel,Glyph.TRASH,"Excluir dados de navegação",act,CLEAR);
        panel.addView(divider(a));
        item(a,d,panel,Glyph.DLCHECK,"Downloads",act,TRANSFERS);
        item(a,d,panel,Glyph.STAR,"Favoritos",act,BOOKMARKS);
        panel.addView(divider(a));
        item(a,d,panel,Glyph.SHARE,"Compartilhar…",act,SHARE);
        item(a,d,panel,Glyph.SEARCH,"Localizar na página",act,FIND);
        LinearLayout dk = item(a,d,panel,Glyph.DESKTOP,"Versão para computador",act,DESKTOP);
        CheckBox dkBox = new CheckBox(a);
        dkBox.setChecked(desktopOn); dkBox.setClickable(false); dkBox.setFocusable(false);
        dk.addView(dkBox);
        panel.addView(divider(a));
        item(a,d,panel,Glyph.SLIDERS,"Configurações",act,SETTINGS);
        LinearLayout ad = item(a,d,panel,Glyph.SHIELD,"Bloqueador de anúncios",act,ADBLOCK);
        Switch adSw = new Switch(a);
        adSw.setChecked(adOn); adSw.setClickable(false); adSw.setFocusable(false);
        ad.addView(adSw);
        item(a,d,panel,Glyph.GLOBE,"DNS de bloqueio",act,DNS);

        d.setContentView(wrap);
        Window w=d.getWindow();
        if(w!=null){
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width=a.getResources().getDisplayMetrics().widthPixels;
            w.setLayout((int)(width*0.86f),WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.TOP|Gravity.END);
            WindowManager.LayoutParams lp=w.getAttributes();
            int rid=a.getResources().getIdentifier("status_bar_height","dimen","android");
            lp.y=rid>0?a.getResources().getDimensionPixelSize(rid):0;
            lp.dimAmount=0.22f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.setCanceledOnTouchOutside(true);
        d.show();
    }

    private static View divider(Activity a){
        View v=new View(a);
        v.setBackgroundColor(0xFFE3E2E8);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(a,1));
        lp.setMargins(dp(a,4),dp(a,6),dp(a,4),dp(a,6));
        v.setLayoutParams(lp);
        return v;
    }

    private static LinearLayout item(Activity a,Dialog d,LinearLayout panel,int type,String label,
                                     Runnable[] act,int idx){
        LinearLayout row=new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a,8),dp(a,4),dp(a,8),dp(a,4));
        row.setMinimumHeight(dp(a,48));
        Glyph g=new Glyph(a,type,0xFF5F6368,22);
        g.setClickable(false);
        row.addView(g,new LinearLayout.LayoutParams(dp(a,34),dp(a,34)));
        TextView t=new TextView(a);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP,16);
        t.setTextColor(0xFF202124);
        t.setPadding(dp(a,12),0,dp(a,8),0);
        row.addView(t,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
        row.setOnClickListener(v->{d.dismiss();if(act[idx]!=null)act[idx].run();});
        panel.addView(row,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }
}
