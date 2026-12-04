package com.arbeon.browser;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Ícone à esquerda da barra de endereço, como no Chrome: lupa (nova guia), ajustes (site seguro) ou aviso (sem HTTPS). */
final class OmniIcon extends View {
    static final int SEARCH = 0, SECURE = 1, WARN = 2;

    private int mode = SEARCH;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    OmniIcon(Context c) {
        super(c);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        f.setStyle(Paint.Style.FILL);
    }

    void setMode(int m) {
        if (m != mode) {
            mode = m;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float u = Math.min(getWidth(), getHeight()) / 24f;
        int col = mode == WARN ? 0xFFD93025 : Fx.NAVY;
        p.setColor(col);
        f.setColor(col);
        p.setStrokeWidth(2.1f * u);
        switch (mode) {
            case SECURE:
                c.drawCircle(7 * u, 7 * u, 2.6f * u, p);
                c.drawLine(12 * u, 7 * u, 20.5f * u, 7 * u, p);
                c.drawLine(3.5f * u, 17 * u, 12 * u, 17 * u, p);
                c.drawCircle(17 * u, 17 * u, 2.6f * u, p);
                break;
            case WARN:
                path.reset();
                path.moveTo(12 * u, 3.5f * u);
                path.lineTo(21 * u, 19.5f * u);
                path.lineTo(3 * u, 19.5f * u);
                path.close();
                c.drawPath(path, p);
                c.drawLine(12 * u, 9.5f * u, 12 * u, 14 * u, p);
                c.drawCircle(12 * u, 16.9f * u, 1.1f * u, f);
                break;
            default:
                c.drawCircle(10.5f * u, 10.5f * u, 6.3f * u, p);
                c.drawLine(15.3f * u, 15.3f * u, 20 * u, 20 * u, p);
                break;
        }
    }
}
