package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 1.1.7: the Advent calendar's drawings, all in code (no emoji, no image files): the gift box, the lock, the tick,
 * an icon per kind of gift, Santa's hat, the garland, the comet and the sleigh with its reindeer. Each draws into a
 * square of side {@code s} at the canvas' origin; the moving ones are drawn once into a bitmap (comet, sleigh).
 */
final class AdventArt {

    static final int RED = 0xFFC8102E, DARK_RED = 0xFF7A0B1C, GOLD = 0xFFF2C14E, WARM = 0xFFFFD27A, WHITE = 0xFFFFFFFF;

    private AdventArt() {
    }

    private static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    private static Paint stroke(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        return p;
    }

    /** A gift box with a ribbon and a bow. */
    static void gift(Canvas c, float s, int box, int ribbon) {
        Paint b = fill(box), r = fill(ribbon);
        c.drawRoundRect(new RectF(s * 0.14f, s * 0.42f, s * 0.86f, s * 0.92f), s * 0.05f, s * 0.05f, b);
        c.drawRoundRect(new RectF(s * 0.08f, s * 0.30f, s * 0.92f, s * 0.46f), s * 0.04f, s * 0.04f, b);
        c.drawRect(s * 0.44f, s * 0.30f, s * 0.56f, s * 0.92f, r);
        c.drawRect(s * 0.08f, s * 0.35f, s * 0.92f, s * 0.41f, r);
        Paint bow = stroke(ribbon, s * 0.06f);
        Path left = new Path();
        left.moveTo(s * 0.5f, s * 0.30f);
        left.cubicTo(s * 0.30f, s * 0.05f, s * 0.15f, s * 0.22f, s * 0.5f, s * 0.30f);
        Path right = new Path();
        right.moveTo(s * 0.5f, s * 0.30f);
        right.cubicTo(s * 0.70f, s * 0.05f, s * 0.85f, s * 0.22f, s * 0.5f, s * 0.30f);
        c.drawPath(left, bow);
        c.drawPath(right, bow);
    }

    /** A small padlock. */
    static void lock(Canvas c, float s, int color) {
        c.drawRoundRect(new RectF(s * 0.2f, s * 0.45f, s * 0.8f, s * 0.92f), s * 0.08f, s * 0.08f, fill(color));
        c.drawArc(new RectF(s * 0.32f, s * 0.12f, s * 0.68f, s * 0.62f), 180, 180, false, stroke(color, s * 0.1f));
    }

    /** A tick. */
    static void tick(Canvas c, float s, int color) {
        Path p = new Path();
        p.moveTo(s * 0.18f, s * 0.52f);
        p.lineTo(s * 0.42f, s * 0.76f);
        p.lineTo(s * 0.84f, s * 0.26f);
        c.drawPath(p, stroke(color, s * 0.12f));
    }

    /** A six-armed snowflake. */
    static void snowflake(Canvas c, float s, int color, float width) {
        Paint p = stroke(color, width);
        float cx = s / 2, cy = s / 2, r = s * 0.45f;
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            float ex = cx + (float) Math.cos(a) * r, ey = cy + (float) Math.sin(a) * r;
            c.drawLine(cx, cy, ex, ey, p);
            for (float f : new float[]{0.55f, 0.78f}) {
                float bx = cx + (float) Math.cos(a) * r * f, by = cy + (float) Math.sin(a) * r * f;
                float len = r * (f > 0.6f ? 0.16f : 0.22f);
                for (int side = -1; side <= 1; side += 2) {
                    double b = a + side * Math.PI / 4;
                    c.drawLine(bx, by, bx + (float) Math.cos(b) * len, by + (float) Math.sin(b) * len, p);
                }
            }
        }
    }

    /** A five-pointed star. */
    static void star(Canvas c, float s, int color) {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + Math.PI / 5 * i;
            float r = (i % 2 == 0 ? 0.46f : 0.2f) * s;
            float x = s / 2 + (float) Math.cos(a) * r, y = s / 2 + (float) Math.sin(a) * r;
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
        c.drawPath(p, fill(color));
    }

    /** The icon of a kind of gift (Advent.COLOR ... GREETING), in {@code color}. */
    static void kind(Canvas c, float s, int kind, int color) {
        switch (kind) {
            case Advent.COLOR: {   // a palette with three dots
                Paint p = fill(color);
                Path pal = new Path();
                pal.addOval(new RectF(s * 0.1f, s * 0.18f, s * 0.9f, s * 0.84f), Path.Direction.CW);
                Path hole = new Path();
                hole.addCircle(s * 0.66f, s * 0.62f, s * 0.08f, Path.Direction.CW);
                pal.op(hole, Path.Op.DIFFERENCE);
                c.drawPath(pal, p);
                int[] dots = {RED, 0xFF4CD787, 0xFF5CA8FF};
                float[][] at = {{0.32f, 0.4f}, {0.5f, 0.32f}, {0.32f, 0.6f}};
                for (int i = 0; i < 3; i++) c.drawCircle(s * at[i][0], s * at[i][1], s * 0.07f, fill(dots[i]));
                break;
            }
            case Advent.WALLPAPER: {   // a photo with a mountain and the sun
                Paint p = stroke(color, s * 0.07f);
                c.drawRoundRect(new RectF(s * 0.1f, s * 0.2f, s * 0.9f, s * 0.8f), s * 0.06f, s * 0.06f, p);
                Path m = new Path();
                m.moveTo(s * 0.18f, s * 0.72f);
                m.lineTo(s * 0.42f, s * 0.44f);
                m.lineTo(s * 0.58f, s * 0.6f);
                m.lineTo(s * 0.68f, s * 0.5f);
                m.lineTo(s * 0.82f, s * 0.72f);
                c.drawPath(m, p);
                c.drawCircle(s * 0.68f, s * 0.34f, s * 0.06f, fill(color));
                break;
            }
            case Advent.BACKDROP:
                snowflake(c, s, color, s * 0.06f);
                break;
            case Advent.STYLE: {   // two buttons, one with a flake
                Paint p = stroke(color, s * 0.06f);
                c.drawRoundRect(new RectF(s * 0.1f, s * 0.22f, s * 0.9f, s * 0.44f), s * 0.11f, s * 0.11f, p);
                c.drawRoundRect(new RectF(s * 0.1f, s * 0.56f, s * 0.9f, s * 0.78f), s * 0.11f, s * 0.11f, p);
                c.save();
                c.translate(s * 0.62f, s * 0.24f);
                snowflake(c, s * 0.18f, color, s * 0.03f);
                c.restore();
                break;
            }
            case Advent.PASSAGE:   // a comet
                comet(c, s, color);
                break;
            case Advent.GREETING:
                gift(c, s, color, RED);
                break;
            default: {   // EFFECT: a sparkle
                Path p = new Path();
                p.moveTo(s * 0.5f, s * 0.08f);
                p.quadTo(s * 0.55f, s * 0.45f, s * 0.92f, s * 0.5f);
                p.quadTo(s * 0.55f, s * 0.55f, s * 0.5f, s * 0.92f);
                p.quadTo(s * 0.45f, s * 0.55f, s * 0.08f, s * 0.5f);
                p.quadTo(s * 0.45f, s * 0.45f, s * 0.5f, s * 0.08f);
                c.drawPath(p, fill(color));
            }
        }
    }

    /** A small comet icon: a star with three tails. */
    static void comet(Canvas c, float s, int color) {
        Paint tail = stroke(color, s * 0.05f);
        tail.setAlpha(150);
        c.drawLine(s * 0.62f, s * 0.38f, s * 0.12f, s * 0.88f, tail);
        c.drawLine(s * 0.55f, s * 0.32f, s * 0.2f, s * 0.6f, tail);
        c.drawLine(s * 0.68f, s * 0.45f, s * 0.4f, s * 0.82f, tail);
        c.save();
        c.translate(s * 0.48f, s * 0.08f);
        star(c, s * 0.42f, color);
        c.restore();
    }

    /** Santa's hat, about twice as wide as high, its tip to the right. */
    static void hat(Canvas c, float w) {
        float h = w * 0.62f;
        Path cone = new Path();
        cone.moveTo(w * 0.1f, h * 0.78f);
        cone.cubicTo(w * 0.2f, h * 0.2f, w * 0.55f, h * 0.02f, w * 0.86f, h * 0.28f);
        cone.lineTo(w * 0.72f, h * 0.42f);
        cone.cubicTo(w * 0.8f, h * 0.55f, w * 0.88f, h * 0.7f, w * 0.9f, h * 0.78f);
        cone.close();
        Paint red = fill(RED);
        red.setShader(new LinearGradient(0, 0, w, h, 0xFFE0263F, 0xFF9E0C22, Shader.TileMode.CLAMP));
        c.drawPath(cone, red);
        c.drawRoundRect(new RectF(0, h * 0.7f, w, h * 0.98f), h * 0.14f, h * 0.14f, fill(0xFFF5F5F2));
        c.drawCircle(w * 0.86f, h * 0.3f, h * 0.13f, fill(0xFFF5F5F2));
    }

    /** Pre-drawn Santa's hat of width {@code w} px. */
    static Bitmap hatBitmap(int w) {
        Bitmap b = Bitmap.createBitmap(w, Math.round(w * 0.62f), Bitmap.Config.ARGB_8888);
        hat(new Canvas(b), w);
        return b;
    }

    /** A garland around {@code r}: a green wavy rope with red and gold baubles. */
    static void garland(Canvas c, RectF r, float dp, float t) {
        Paint rope = stroke(0xFF1F6B3A, 5 * dp);
        Paint leaves = stroke(0xFF2E8B57, 2 * dp);
        Path p = new Path();
        p.addRoundRect(r, 18 * dp, 18 * dp, Path.Direction.CW);
        c.drawPath(p, rope);
        c.drawPath(p, leaves);
        android.graphics.PathMeasure m = new android.graphics.PathMeasure(p, true);
        float len = m.getLength();
        float[] pos = new float[2];
        int n = Math.max(8, Math.round(len / (34 * dp)));
        Paint ball = fill(RED);
        for (int i = 0; i < n; i++) {
            m.getPosTan(len * i / n, pos, null);
            ball.setColor(i % 3 == 1 ? GOLD : i % 3 == 2 ? 0xFFF5F5F2 : RED);
            ball.setAlpha(i % 3 == 2 ? Math.round(160 + 95 * (0.5f + 0.5f * (float) Math.sin(t * 2 + i))) : 255);
            c.drawCircle(pos[0], pos[1], 3.6f * dp, ball);
        }
    }

    /** The comet for Home's sky, pre-drawn: head on the right, tail to the left, {@code w} x {@code h}. */
    static Bitmap cometBitmap(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float hx = w - h * 0.5f, hy = h * 0.5f;
        Paint tail = new Paint(Paint.ANTI_ALIAS_FLAG);
        tail.setShader(new LinearGradient(0, hy, hx, hy, 0x00FFF3C4, 0xCCFFF3C4, Shader.TileMode.CLAMP));
        Path p = new Path();
        p.moveTo(0, hy);
        p.lineTo(hx, hy - h * 0.16f);
        p.lineTo(hx, hy + h * 0.16f);
        p.close();
        c.drawPath(p, tail);
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(hx, hy, h * 0.5f, 0xCCFFF3C4, 0x00FFF3C4, Shader.TileMode.CLAMP));
        c.drawCircle(hx, hy, h * 0.5f, glow);
        c.save();
        c.translate(hx - h * 0.22f, hy - h * 0.22f);
        star(c, h * 0.44f, 0xFFFFF8E1);
        c.restore();
        return b;
    }

    /**
     * Santa's sleigh with two pairs of reindeer, a silhouette with a few warm touches, flying left (reindeer
     * first). {@code w} x about {@code w / 3}.
     */
    static Bitmap sleighBitmap(int w) {
        int h = Math.round(w / 3f);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint body = fill(0xE6141A26);
        Paint warm = fill(0xFFFFD27A);
        float u = w / 300f;   // drawn on a 300 x 100 grid
        // Reindeer: two pairs, leading at the left.
        for (int i = 0; i < 2; i++) reindeer(c, (20 + i * 62) * u, 46 * u, u, body);
        // The reins.
        Paint rein = stroke(0xCCFFD27A, 1.2f * u);
        c.drawLine(52 * u, 50 * u, 196 * u, 58 * u, rein);
        // The sleigh, its runner curling up at the front.
        Path sleigh = new Path();
        sleigh.moveTo(190 * u, 52 * u);
        sleigh.lineTo(262 * u, 48 * u);
        sleigh.cubicTo(276 * u, 46 * u, 282 * u, 60 * u, 270 * u, 72 * u);
        sleigh.lineTo(200 * u, 74 * u);
        sleigh.close();
        c.drawPath(sleigh, body);
        Paint runner = stroke(0xE6141A26, 3 * u);
        Path run = new Path();
        run.moveTo(188 * u, 80 * u);
        run.lineTo(268 * u, 80 * u);
        run.cubicTo(278 * u, 80 * u, 282 * u, 72 * u, 276 * u, 66 * u);
        c.drawPath(run, runner);
        c.drawLine(204 * u, 74 * u, 204 * u, 80 * u, runner);
        c.drawLine(256 * u, 74 * u, 256 * u, 80 * u, runner);
        Path run2 = new Path();
        run2.moveTo(188 * u, 80 * u);
        run2.quadTo(178 * u, 80 * u, 182 * u, 72 * u);
        c.drawPath(run2, runner);
        // Santa: body, head, hat, and the sack behind him.
        c.drawCircle(240 * u, 30 * u, 16 * u, body);   // the sack
        c.drawRoundRect(new RectF(210 * u, 28 * u, 232 * u, 52 * u), 6 * u, 6 * u, body);
        c.drawCircle(220 * u, 22 * u, 7 * u, body);
        Path cap = new Path();
        cap.moveTo(213 * u, 19 * u);
        cap.lineTo(227 * u, 17 * u);
        cap.lineTo(208 * u, 8 * u);
        cap.close();
        c.drawPath(cap, fill(0xFFC8102E));
        c.drawCircle(207 * u, 8 * u, 2.2f * u, fill(0xFFF5F5F2));
        // A warm lantern at the front of the sleigh.
        c.drawCircle(192 * u, 50 * u, 2.5f * u, warm);
        return b;
    }

    /** One reindeer, galloping, its head to the left at ({@code x}, {@code y}). */
    private static void reindeer(Canvas c, float x, float y, float u, Paint body) {
        c.drawOval(new RectF(x + 8 * u, y - 4 * u, x + 44 * u, y + 12 * u), body);   // body
        Path neck = new Path();
        neck.moveTo(x + 14 * u, y + 2 * u);
        neck.lineTo(x + 4 * u, y - 12 * u);
        neck.lineTo(x + 12 * u, y - 14 * u);
        neck.lineTo(x + 20 * u, y - 2 * u);
        neck.close();
        c.drawPath(neck, body);
        c.drawOval(new RectF(x - 4 * u, y - 18 * u, x + 10 * u, y - 10 * u), body);   // head
        Paint line = stroke(body.getColor(), 2 * u);
        // Antlers.
        c.drawLine(x + 6 * u, y - 17 * u, x + 4 * u, y - 28 * u, line);
        c.drawLine(x + 4 * u, y - 24 * u, x - 2 * u, y - 28 * u, line);
        c.drawLine(x + 8 * u, y - 17 * u, x + 12 * u, y - 27 * u, line);
        c.drawLine(x + 11 * u, y - 23 * u, x + 16 * u, y - 26 * u, line);
        // Legs, stretched in a gallop.
        Paint leg = stroke(body.getColor(), 2.6f * u);
        c.drawLine(x + 14 * u, y + 8 * u, x + 2 * u, y + 18 * u, leg);
        c.drawLine(x + 18 * u, y + 9 * u, x + 8 * u, y + 20 * u, leg);
        c.drawLine(x + 38 * u, y + 8 * u, x + 50 * u, y + 16 * u, leg);
        c.drawLine(x + 34 * u, y + 9 * u, x + 44 * u, y + 20 * u, leg);
    }
}
