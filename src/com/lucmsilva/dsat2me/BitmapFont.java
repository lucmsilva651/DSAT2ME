package com.lucmsilva.dsat2me;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * 8x8 bitmap font, full ASCII 32-127, atlas in res/font.png
 * (white glyphs on top, black below for shadows), extracted from
 * toolkit/font-source.png by toolkit/gen-font.py.
 */
public final class BitmapFont {
    public static final int CHAR_W = 8;
    public static final int ADVANCE = 6; // tighter letter spacing
    public static final int CHAR_H = 8;
    private static final int COLS = 16;
    private static Image atlas;
    private static Image atlasBig;
    public static final int BIG_ADVANCE = 12;
    public static final int BIG_H = 16;

    private BitmapFont() { }

    private static Image atlas() {
        if (atlas == null) {
            try {
                atlas = Image.createImage("/font.png");
            } catch (Throwable t) {
                atlas = null;
            }
        }
        return atlas;
    }

    public static int width(String s) {
        return s.length() * ADVANCE;
    }

    public static void draw(Graphics g, String s, int x, int y) {
        draw(g, s, x, y, false);
    }

    private static void draw(Graphics g, String s, int x, int y, boolean black) {
        Image img = atlas();
        if (img == null) {
            g.drawString(s, x, y, Graphics.TOP | Graphics.LEFT);
            return;
        }
        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i) - 32;
            if (c < 0 || c > 95) c = 31; // '?'
            int sx = (c % COLS) * CHAR_W;
            int sy = (c / COLS) * CHAR_H + (black ? 6 * CHAR_H : 0);
            g.drawRegion(img, sx, sy, CHAR_W, CHAR_H, 0,
                x + i * ADVANCE, y, Graphics.TOP | Graphics.LEFT);
        }
    }

    /** 2x pixel-perfect scale for screen titles, atlas in res/font2.png. */
    public static void drawBig(Graphics g, String s, int x, int y) {
        if (atlasBig == null) {
            try {
                atlasBig = Image.createImage("/font2.png");
            } catch (Throwable t) {
                draw(g, s, x, y);
                return;
            }
        }
        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i) - 32;
            if (c < 0 || c > 95) c = 31;
            int sx = (c % COLS) * 16;
            int sy = (c / COLS) * 16;
            g.drawRegion(atlasBig, sx, sy, 16, 16, 0,
                x + i * BIG_ADVANCE, y, Graphics.TOP | Graphics.LEFT);
        }
    }

    /** Drop the big atlas when menus are not visible. */
    public static void unloadBig() {
        atlasBig = null;
    }

    public static int widthBig(String s) {
        return s.length() * BIG_ADVANCE;
    }

    /** White text with a 1px black shadow, readable over satellite imagery. */
    public static void drawShadowed(Graphics g, String s, int x, int y) {
        draw(g, s, x + 1, y + 1, true);
        draw(g, s, x, y, false);
    }
}
