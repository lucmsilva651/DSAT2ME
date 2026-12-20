package com.lucmsilva.dsat2me;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Calendar;
import java.util.Hashtable;
import java.util.TimeZone;
import java.util.Vector;
import javax.microedition.io.Connector;
import javax.microedition.io.HttpConnection;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * DSAT2ME: GOES-19 TMS tiles from DSAT/CPTEC-INPE, fetched through the
 * local HTTP proxy only (old phones cannot do modern TLS or raw sockets).
 * Arrows: pan. #: zoom +. *: zoom -. 0: home. 5: refresh. 9: about.
 *
 * Tile grid: PNG 256x256, zoom 2-8, origin lon -100, bottom lat -90,
 * resolution 0.703125 degrees/pixel at zoom 0, TMS y (origin at the
 * bottom). The proxy reprojects DSAT full-disk products into this
 * grid; the app never talks to CPTEC directly.
 */
public class MapCanvas extends Canvas implements Runnable {

    // Proxy base from the JAR manifest (DSAT2ME-Base-URL, http only) or
    // the last IP typed on the phone, saved in RMS. No direct connection.
    private String base;
    private String proxyBase;
    private boolean showIpEntry;
    private String ipText = "";
    private static final int TILE = 256;
    // Fixed-point microdegrees: no double/float in this app.
    // The LG C199 JVM hangs executing double; fixed-point only.
    private static final int ORIGIN_LON_E6 = -100000000; // left edge
    private static final int BOTTOM_LAT_E6 = -90000000;  // bottom edge (TMS)
    private static final int RES0_E6 = 703125; // microdegrees/pixel at zoom 0
    private static final int MIN_ZOOM = 2;
    private static final int MAX_ZOOM = 8;
    private static final int PAN_PX = 64;

    // Midpoint between Piquete and Cachoeira Paulista (CPTEC)
    private static final int HOME_LON_E6 = -44919256; // midpoint + one pan step right at z8
    private static final int HOME_LAT_E6 = -22635000;

    private final DsatMidlet midlet;
    private boolean showAbout;
    private boolean showError;
    private String errorText = "";
    private int dialogScroll;
    private long splashUntil;
    private Image splashLogo;
    private boolean showMenu;
    private boolean showExitConfirm;
    private int menuSel;
    private boolean showLanguage;
    private int langSel;
    private static final String[] PRODUCTS = {
        "true_color_ch13_dsa", "ch13_cpt_DSA", "ch02",
        "natural_color", "airmass", "night_microphysics", "ash",
        "dust", "so2", "fire_temperature", "convective_storm"
    };
    private static final String[] PRODUCT_NAMES = {
        "True-Color + IR", "CH13 IR (DSA)", "CH02 VIS",
        "Natural Color", "Airmass", "Night Microphysics", "Ash",
        "Dust", "SO2", "Fire Temperature", "Day Convection"
    };
    private int product;
    private boolean showProducts;
    private int productSel;

    private int centerLonE6 = HOME_LON_E6;
    private int centerLatE6 = HOME_LAT_E6;
    private int zoom = 8;
    private String timestamp; // AAAAMMDDHHMM UTC
    private long viewLeftPx;
    private long viewBottomPy;
    private int viewResE6;

    private Image offscreen;  // assembled viewport, screen-sized
    private String status = "Loading...";
    private String lastError = "";
    private boolean dirty = true;
    private volatile boolean running;
    private Thread worker;

    // Cache holds only the tiles of the current viewport; anything
    // not being viewed is unloaded immediately.
    private Hashtable cache = new Hashtable(); // key -> PNG byte[]
    private volatile int generation;
    private int[] queueTx;
    private int[] queueTy;
    private int[] queueDx;
    private int[] queueDy;
    private int queuePos;
    private int queueOk;
    private Graphics loadGraphics;

    public MapCanvas(DsatMidlet midlet) {
        this.midlet = midlet;
        String b = midlet.getAppProperty("DSAT2ME-Base-URL");
        if (b != null && b.startsWith("http://")) proxyBase = b;
        String savedIp = loadProxyIp();
        if (savedIp != null) {
            proxyBase = new StringBuffer("http://").append(savedIp)
                .append(":8080/tiles/").toString();
            ipText = savedIp;
        }
        // Proxy only: old phones cannot reach CPTEC directly.
        this.base = proxyBase;
        if (proxyBase == null) showIpEntry = true;
        int savedLang = loadLang();
        if (savedLang >= 0) {
            Lang.current = savedLang;
        } else {
            showLanguage = true; // first run: pick a language (in English)
            langSel = Lang.PT;
        }
        setFullScreenMode(true);
        timestamp = recentTimestamp(20);
        splashUntil = System.currentTimeMillis() + 2500;
        try {
            splashLogo = Image.createImage("/logo.png");
        } catch (Throwable t) {
            splashLogo = null;
        }
    }

    public void start() {
        if (!running) {
            running = true;
            worker = new Thread(this);
            worker.start();
        }
        repaint();
    }

    public void stop() {
        running = false;
    }


    // ---------- input ----------

    protected void keyPressed(int keyCode) {
        if (showExitConfirm) {
            if (keyCode == KEY_POUND || getGameAction(keyCode) == FIRE) {
                midlet.exit();
            } else {
                showExitConfirm = false;
                repaint();
            }
            return;
        }
        if (showLanguage) { languageKey(keyCode); return; }
        if (showProducts) { productKey(keyCode); return; }
        if (showMenu) { menuKey(keyCode); return; }
        if (isLeftSoftKey(keyCode)) {
            showMenu = true; menuSel = 0; menuClosing = false; startAnim(-1); listOffset = 0; repaint(); return;
        }
        if (isRightSoftKey(keyCode)) {
            showExitConfirm = true; repaint(); return;
        }
        if (showError) {
            int a = getGameAction(keyCode);
            if (a == UP) { if (dialogScroll > 0) dialogScroll--; }
            else if (a == DOWN) dialogScroll++;
            else { showError = false; showIpEntry = true; }
            repaint(); return;
        }
        if (showAbout) {
            int a = getGameAction(keyCode);
            if (a == UP) { if (dialogScroll > 0) dialogScroll--; }
            else if (a == DOWN) dialogScroll++;
            else showAbout = false;
            repaint(); return;
        }
        if (showIpEntry) { ipKey(keyCode); return; }
        if (keyCode == KEY_NUM9) { showAbout = true; dialogScroll = 0; repaint(); return; }
        int action = getGameAction(keyCode);
        int stepE6 = PAN_PX * resolutionE6();
        if (action == LEFT) {
            centerLonE6 -= stepE6;
        } else if (action == RIGHT) {
            centerLonE6 += stepE6;
        } else if (action == UP) {
            centerLatE6 += stepE6;
        } else if (action == DOWN) {
            centerLatE6 -= stepE6;
        } else if (keyCode == KEY_POUND) {
            if (zoom < MAX_ZOOM) zoom++;
        } else if (keyCode == KEY_STAR) {
            if (zoom > MIN_ZOOM) zoom--;
        } else if (keyCode == KEY_NUM0) {
            centerLonE6 = HOME_LON_E6;
            centerLatE6 = HOME_LAT_E6;
        } else if (keyCode == KEY_NUM5) {
            timestamp = recentTimestamp(20);
            cache.clear();
            cache.clear();
        } else {
            return;
        }
        markDirty();
        repaint();
    }

    // ---------- drawing ----------

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        if (System.currentTimeMillis() < splashUntil) {
            drawSplash(g, w, h);
            repaint();
            return;
        }
        g.setColor(0x101418);
        g.fillRect(0, 0, w, h);
        if (offscreen != null) {
            g.drawImage(offscreen, 0, 0, Graphics.TOP | Graphics.LEFT);
            drawOutlines(g, w, h);
            drawCities(g, w, h);
        }
        // HUD: top bar (title) and bottom bar (menu/status/exit)
        g.setColor(0x0A0E14);
        g.fillRect(0, 0, w, 12);
        g.setColor(0x66CCFF);
        g.drawLine(0, 12, w, 12);
        BitmapFont.draw(g, "DSAT2ME", (w - 7 * BitmapFont.ADVANCE) / 2, 2);
        g.setColor(0x0A0E14);
        g.fillRect(0, h - 12, w, 12);
        g.setColor(0x66CCFF);
        g.drawLine(0, h - 13, w, h - 13);
        BitmapFont.draw(g, status, (w - status.length() * BitmapFont.ADVANCE) / 2, h - 10);
        // center crosshair
        g.setColor(0xFFDD33);
        g.drawLine(w / 2 - 6, h / 2, w / 2 - 2, h / 2);
        g.drawLine(w / 2 + 2, h / 2, w / 2 + 6, h / 2);
        g.drawLine(w / 2, h / 2 - 6, w / 2, h / 2 - 2);
        g.drawLine(w / 2, h / 2 + 2, w / 2, h / 2 + 6);
        BitmapFont.draw(g, Lang.t(Lang.MENU), 3, h - 10);
        BitmapFont.draw(g, Lang.t(Lang.EXIT), w - 4 - Lang.t(Lang.EXIT).length() * BitmapFont.ADVANCE, h - 10);
        if (showAbout) drawAbout(g, w, h);
        if (showError) drawError(g, w, h);
        if (showIpEntry) drawIpEntry(g, w, h);
        if (showMenu) drawMenu(g, w, h);
        if (showProducts) drawProducts(g, w, h);
        if (showLanguage) drawLanguage(g, w, h);
        if (showExitConfirm) drawExitConfirm(g, w, h);
    }

    // ---------- worker: async incremental tile loading ----------
    // One tile per iteration, repainting after each, so the UI never
    // blocks waiting for the whole viewport. A generation counter
    // cancels stale loads the moment the user pans or zooms.

    public void run() {
        while (running) {
            try {
                if (dirty) {
                    dirty = false;
                    startLoad();
                } else if (queueTx != null && queuePos < queueTx.length) {
                    loadNextTile();
                } else {
                    Thread.sleep(50);
                }
            } catch (Throwable t) {
                errorText = new StringBuffer(t.getClass().getName())
                    .append(": ").append(t.getMessage())
                    .append(" | base=").append(base)
                    .append(" zoom=").append(zoom).toString();
                showError = true;
                dialogScroll = 0;
                status = Lang.t(Lang.ERROR);
                queueTx = null;
                repaint();
                sendLog(errorText);
            }
        }
    }

    private void markDirty() {
        generation++;
        dirty = true;
    }

    private void startLoad() {
        if (base == null) {
            showIpEntry = true;
            status = Lang.t(Lang.NO_PROXY_SET);
            repaint();
            return;
        }
        int w = getWidth();
        int h = getHeight();
        int resE6 = resolutionE6();
        long centerPx = (centerLonE6 - ORIGIN_LON_E6) / resE6;
        long centerPy = (centerLatE6 - BOTTOM_LAT_E6) / resE6;
        long leftPx = centerPx - w / 2;
        long bottomPy = centerPy - h / 2;
        viewLeftPx = leftPx; viewBottomPy = bottomPy; viewResE6 = resE6;
        int tileX0 = (int) floorDiv(leftPx, TILE);
        int tileY0 = (int) floorDiv(bottomPy, TILE);
        int tileX1 = (int) floorDiv(leftPx + w - 1, TILE);
        int tileY1 = (int) floorDiv(bottomPy + h - 1, TILE);
        int cols = tileX1 - tileX0 + 1;
        int rows = tileY1 - tileY0 + 1;
        queueTx = new int[cols * rows];
        queueTy = new int[cols * rows];
        queueDx = new int[cols * rows];
        queueDy = new int[cols * rows];
        int i = 0;
        // Keep only tiles still in view; unload everything else now.
        Hashtable kept = new Hashtable();
        for (int ty = tileY0; ty <= tileY1; ty++) {
            for (int tx = tileX0; tx <= tileX1; tx++) {
                queueTx[i] = tx;
                queueTy[i] = ty;
                queueDx[i] = (int) (tx * TILE - leftPx);
                queueDy[i] = h - (int) (ty * TILE - bottomPy) - TILE;
                i++;
                String key = tileKey(tx, ty);
                Object hit = cache.get(key);
                if (hit != null) kept.put(key, hit);
            }
        }
        cache = kept;
        queuePos = 0;
        queueOk = 0;
        Image img = Image.createImage(w, h);
        loadGraphics = img.getGraphics();
        loadGraphics.setColor(0x101418);
        loadGraphics.fillRect(0, 0, w, h);
        offscreen = img;
        status = new StringBuffer("t 0/").append(queueTx.length).toString();
        repaint();
    }

    private String tileKey(int tx, int ty) {
        return new StringBuffer(timestamp).append('/').append(zoom)
            .append('/').append(tx).append('/').append(ty).toString();
    }

    private void loadNextTile() {
        int gen = generation;
        int tx = queueTx[queuePos];
        int ty = queueTy[queuePos];
        int dx = queueDx[queuePos];
        int dy = queueDy[queuePos];
        queuePos++;
        byte[] png = fetchTile(tx, ty);
        if (gen != generation) return; // stale: user moved on
        if (png != null) {
            try {
                Image tile = Image.createImage(png, 0, png.length);
                loadGraphics.drawImage(tile, dx, dy,
                    Graphics.TOP | Graphics.LEFT);
                queueOk++;
            } catch (Throwable t) {
                // invalid tile: keep background
            }
        }
        status = new StringBuffer("t ").append(queueOk).append('/')
            .append(queueTx.length).toString();
        repaint();
        if (queuePos >= queueTx.length) {
            if (queueOk == 0) {
                errorText = new StringBuffer(Lang.t(Lang.NO_TILES))
                    .append(lastError).append(" | base=").append(base)
                    .append(" zoom=").append(zoom).toString();
                showError = true;
                dialogScroll = 0;
                status = Lang.t(Lang.ERROR);
                repaint();
                sendLog(errorText);
            } else {
                showIpEntry = false;
            }
            queueTx = null;
        }
    }

    private int resolutionE6() {
        return (RES0_E6 + (1 << (zoom - 1))) >> zoom;
    }

    private static long floorDiv(long a, long b) {
        long q = a / b;
        if ((a % b != 0) && ((a < 0) != (b < 0))) q--;
        return q;
    }

    // Softkey codes vary by vendor: Nokia/LG -6/-7, others 21/22, -21/-22
    private boolean isLeftSoftKey(int k) {
        return k == -6 || k == 21 || k == -21;
    }
    private boolean isRightSoftKey(int k) {
        return k == -7 || k == 22 || k == -22;
    }

    private void productKey(int keyCode) {
        int action = getGameAction(keyCode);
        if (action == UP) {
            productSel = (productSel + PRODUCTS.length - 1)
                % PRODUCTS.length;
        } else if (action == DOWN) {
            productSel = (productSel + 1) % PRODUCTS.length;
        } else if (action == FIRE || keyCode == KEY_POUND
                || isLeftSoftKey(keyCode)) {
            product = productSel;
            showProducts = false;
            cache.clear();
            status = PRODUCT_NAMES[product];
            markDirty();
        } else if (isRightSoftKey(keyCode) || keyCode == KEY_STAR) {
            showProducts = false;
            showMenu = true;
            startAnim(-1);
        }
        repaint();
    }

    private void languageKey(int keyCode) {
        int action = getGameAction(keyCode);
        if (action == UP || action == DOWN) {
            langSel = 1 - langSel;
        } else if (action == FIRE || keyCode == KEY_POUND
                || isLeftSoftKey(keyCode)) {
            Lang.current = langSel;
            saveLang(langSel);
            showLanguage = false;
            showMenu = true;
            startAnim(-1);
        } else if (isRightSoftKey(keyCode) || keyCode == KEY_STAR) {
            showLanguage = false;
            showMenu = true;
            startAnim(-1);
        }
        repaint();
    }

    private int loadLang() {
        try {
            javax.microedition.rms.RecordStore rs =
                javax.microedition.rms.RecordStore.openRecordStore("dsat2me", true);
            int v = -1;
            if (rs.getNumRecords() > 1) {
                byte[] data = rs.getRecord(2);
                if (data != null && data.length > 0) v = data[0];
            }
            rs.closeRecordStore();
            return v;
        } catch (Throwable t) {
            return -1;
        }
    }

    private void saveLang(int v) {
        try {
            javax.microedition.rms.RecordStore rs =
                javax.microedition.rms.RecordStore.openRecordStore("dsat2me", true);
            byte[] data = new byte[] { (byte) v };
            if (rs.getNumRecords() > 1) rs.setRecord(2, data, 0, 1);
            else {
                if (rs.getNumRecords() == 0) rs.addRecord(new byte[0], 0, 0);
                rs.addRecord(data, 0, 1);
            }
            rs.closeRecordStore();
        } catch (Throwable t) {
            // saving is best-effort
        }
    }

    private void menuKey(int keyCode) {
        int action = getGameAction(keyCode);
        if (isRightSoftKey(keyCode) || keyCode == KEY_STAR) {
            showMenu = false;
            showExitConfirm = true;
            startAnim(1);
        } else if (action == UP) {
            menuSel = (menuSel + 7) % 8;
        } else if (action == DOWN) {
            menuSel = (menuSel + 1) % 8;
        } else if (action == FIRE || keyCode == KEY_POUND
                || isLeftSoftKey(keyCode)) {
            showMenu = false;
            if (menuSel == 0) {
                if (zoom < MAX_ZOOM) zoom++;
                markDirty();
            } else if (menuSel == 1) {
                if (zoom > MIN_ZOOM) zoom--;
                markDirty();
            } else if (menuSel == 2) {
                centerLonE6 = HOME_LON_E6;
                centerLatE6 = HOME_LAT_E6;
                markDirty();
            } else if (menuSel == 3) {
                timestamp = recentTimestamp(20);
                cache.clear();
                cache.clear();
                markDirty();
            } else if (menuSel == 4) {
                productSel = product;
                showProducts = true; startAnim(1);
            } else if (menuSel == 5) {
                showIpEntry = true;
            } else if (menuSel == 6) {
                langSel = Lang.current;
                showLanguage = true; startAnim(1);
            } else if (menuSel == 7) {
                showAbout = true;
            }
        }
        repaint();
    }


    private void drawSplash(Graphics g, int w, int h) {
        g.setColor(0x0A0E14);
        g.fillRect(0, 0, w, h);
        if (splashLogo != null) {
            g.drawImage(splashLogo, (w - splashLogo.getWidth()) / 2,
                h / 2 - splashLogo.getHeight() / 2 - 14,
                Graphics.TOP | Graphics.LEFT);
        }
        BitmapFont.draw(g, "DSAT2ME", w / 2 - 21, h / 2 + 46);
        BitmapFont.draw(g, "GOES-19 viewer", w / 2 - 42, h / 2 + 56);
        BitmapFont.draw(g, Lang.t(Lang.LOADING), (w - Lang.t(Lang.LOADING).length() * BitmapFont.ADVANCE) / 2, h - 24);
    }

    // Fullscreen screens (no popups): 1.5x font, horizontal slide
    // transitions (enter from the right, back to the left), timed
    // ease-out so the animation is smooth regardless of frame rate.
    private long animStart;
    private int animDir = 1;
    private int listOffset;
    private int listTarget;

    private boolean menuClosing;

    private void closeMenu() {
        menuClosing = true;
        startAnim(1); // slides down and out
    }

    private void unloadMenus() {
        showMenu = false;
        showProducts = false;
        showLanguage = false;
        menuClosing = false;
        listOffset = 0;
        listTarget = 0;
        animStart = 0;
        BitmapFont.unloadBig();
    }

    private void startAnim(int dir) {
        animDir = dir;
        animStart = System.currentTimeMillis();
    }

    private int animX(int w) {
        long elapsed = System.currentTimeMillis() - animStart;
        if (elapsed >= 200) return 0;
        repaint();
        // ease-out cubic, fixed point: remaining = (1-t)^3
        int t = (int) (elapsed * 256 / 200);
        int rem = 256 - t;
        int eased = rem * rem * rem / 65536;
        return animDir * w * eased / 256;
    }

    private void screenBg(Graphics g, int w, int h, String title) {
        g.setColor(0x0A0E14);
        g.fillRect(0, 0, w, h);
        g.setColor(0x12222E);
        g.fillRect(0, 0, w, 28);
        g.setColor(0x66CCFF);
        g.drawLine(0, 28, w, 28);
        BitmapFont.drawBig(g, title, 12, 8);
        // softkey guides, like native phone menus
        g.setColor(0x0A0E14);
        g.fillRect(0, h - 14, w, 14);
        g.setColor(0x66CCFF);
        g.drawLine(0, h - 15, w, h - 15);
        BitmapFont.draw(g, Lang.t(Lang.SELECT), 4, h - 12);
        BitmapFont.draw(g, Lang.t(Lang.BACK), w - 4 - Lang.t(Lang.BACK).length() * BitmapFont.ADVANCE, h - 12);
    }

    private void drawList(Graphics g, int w, int h, String title,
            String[] items, int sel, int current, int slideX) {
        g.translate(slideX, 0);
        screenBg(g, w, h, title);
        int rowH = 18;
        int visible = (h - 52) / rowH;
        listTarget = sel - visible / 2;
        if (listTarget < 0) listTarget = 0;
        if (listTarget > items.length - visible)
            listTarget = items.length - visible;
        if (listTarget < 0) listTarget = 0;
        if (listOffset != listTarget) {
            listOffset += (listTarget > listOffset) ? 1 : -1;
            repaint();
        }
        for (int i = 0; i < visible && listOffset + i < items.length; i++) {
            int idx = listOffset + i;
            int y = 36 + i * rowH;
            if (idx == sel) {
                g.setColor(0x1C4E6E);
                g.fillRect(0, y - 3, w, rowH);
                g.setColor(0x66CCFF);
                g.fillRect(0, y - 3, 4, rowH);
            }
            String label = new StringBuffer(idx == current ? "* " : "  ").append(items[idx]).toString();
            BitmapFont.draw(g, label, 14, y + 2);
        }
        g.translate(-slideX, 0);
    }

    private void drawMenu(Graphics g, int w, int h) {
        // Menu slides up on enter, down on exit, same 200ms.
        long elapsed = System.currentTimeMillis() - animStart;
        int slideY;
        if (elapsed >= 200) {
            if (menuClosing) {
                unloadMenus();
                repaint();
                return;
            }
            slideY = 0;
        } else {
            repaint();
            int t = (int) (elapsed * 256 / 200);
            int rem = 256 - t;
            int eased = rem * rem * rem / 65536;
            slideY = menuClosing ? h * t * t / 65536
                                 : h * eased / 256;
        }
        g.translate(0, slideY);
        drawList(g, w, h, Lang.t(Lang.MENU), Lang.menu(), menuSel, -1, 0);
        g.translate(0, -slideY);
    }

    private void drawProducts(Graphics g, int w, int h) {
        drawList(g, w, h, Lang.t(Lang.PRODUCT), PRODUCT_NAMES, productSel, product, animX(w));
    }

    private void drawLanguage(Graphics g, int w, int h) {
        // Language picker is always in English.
        drawList(g, w, h, "Language",
            new String[] { "Portugues", "English" }, langSel, Lang.current,
            animX(w));
    }

    private void drawExitConfirm(Graphics g, int w, int h) {
        int slideX = animX(w);
        g.translate(slideX, 0);
        screenBg(g, w, h, Lang.t(Lang.EXIT));
        BitmapFont.drawBig(g, Lang.t(Lang.EXIT_Q), 14, h / 2 - 24);
        BitmapFont.drawBig(g, new StringBuffer("#: ").append(Lang.t(Lang.YES)).toString(), 14, h / 2 + 8);
        BitmapFont.drawBig(g, new StringBuffer("*: ").append(Lang.t(Lang.NO)).toString(), 14, h / 2 + 36);
        g.translate(-slideX, 0);
    }

    private void ipKey(int keyCode) {
        if (keyCode >= KEY_NUM0 && keyCode <= KEY_NUM0 + 9) {
            if (ipText.length() < 15)
                ipText = new StringBuffer(ipText)
                    .append((char) keyCode).toString();
        } else if (keyCode == KEY_STAR) {
            if (ipText.length() < 15)
                ipText = new StringBuffer(ipText).append('.').toString();
        } else if (getGameAction(keyCode) == LEFT) {
            if (ipText.length() > 0)
                ipText = ipText.substring(0, ipText.length() - 1);
        } else if (keyCode == KEY_POUND) {
            if (ipText.length() >= 7) {
                saveProxyIp(ipText);
                proxyBase = new StringBuffer("http://").append(ipText)
                    .append(":8080/tiles/").toString();
                base = proxyBase;
                showIpEntry = false;
                status = Lang.t(Lang.TRYING);
                markDirty();
            }
        }
        repaint();
    }

    private String loadProxyIp() {
        try {
            javax.microedition.rms.RecordStore rs =
                javax.microedition.rms.RecordStore.openRecordStore("dsat2me", true);
            String ip = null;
            if (rs.getNumRecords() > 0) {
                byte[] data = rs.getRecord(1);
                if (data != null && data.length > 0) ip = new String(data);
            }
            rs.closeRecordStore();
            return ip;
        } catch (Throwable t) {
            return null;
        }
    }

    private void saveProxyIp(String ip) {
        try {
            javax.microedition.rms.RecordStore rs =
                javax.microedition.rms.RecordStore.openRecordStore("dsat2me", true);
            byte[] data = ip.getBytes();
            if (rs.getNumRecords() > 0) rs.setRecord(1, data, 0, data.length);
            else rs.addRecord(data, 0, data.length);
            rs.closeRecordStore();
        } catch (Throwable t) {
            // saving is best-effort
        }
    }

    private void drawIpEntry(Graphics g, int w, int h) {
        String[] lines = {
            Lang.t(Lang.CONN_FAILED),
            "",
            Lang.t(Lang.TYPE_IP),
            Lang.t(Lang.PC_PROXY),
            "",
            "",
            new StringBuffer(ipText).append('_').toString(),
            "",
            Lang.t(Lang.DOT_ERASE),
            Lang.t(Lang.CONNECT),
            "",
            Lang.t(Lang.NO_PROXY),
            "README.MD",
            ""
        };
        drawDialog(g, w, h, Lang.t(Lang.PROXY_IP), lines);
    }

    private void sendLog(String msg) {
        if (base == null) return;
        try {
            String root = base.substring(0, base.length() - 6); // strip tiles/
            HttpConnection conn = (HttpConnection) Connector.open(
                new StringBuffer(root).append("log").toString());
            conn.setRequestMethod(HttpConnection.POST);
            java.io.OutputStream out = conn.openOutputStream();
            out.write(msg.getBytes());
            out.close();
            conn.getResponseCode();
            conn.close();
        } catch (Throwable t) {
            // logging is best-effort
        }
    }

    // Fullscreen scrollable text screen, big font, arrows scroll
    // when the content is taller than the screen (multires).
    private void drawDialog(Graphics g, int w, int h, String title,
            String[] lines) {
        int slideX = animX(w);
        g.translate(slideX, 0);
        screenBg(g, w, h, title);
        int rowH = 15;
        int visible = (h - 52) / rowH;
        int maxChars = (w - 24) / BitmapFont.ADVANCE;
        if (maxChars < 8) maxChars = 8;
        java.util.Vector wrapped = new java.util.Vector();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            while (line.length() > maxChars) {
                int cut = line.lastIndexOf(' ', maxChars);
                if (cut <= 0) cut = maxChars;
                wrapped.addElement(line.substring(0, cut));
                line = line.substring(cut).trim();
            }
            wrapped.addElement(line);
        }
        int maxScroll = wrapped.size() - visible;
        if (maxScroll < 0) maxScroll = 0;
        if (dialogScroll > maxScroll) dialogScroll = maxScroll;
        if (dialogScroll < 0) dialogScroll = 0;
        int y = 38;
        for (int i = dialogScroll;
                i < wrapped.size() && i < dialogScroll + visible; i++) {
            BitmapFont.draw(g, (String) wrapped.elementAt(i), 12, y + 2);
            y += rowH;
        }
        g.translate(-slideX, 0);
    }

    private void drawError(Graphics g, int w, int h) {
        int wrap = (w - 24) / BitmapFont.BIG_ADVANCE;
        if (wrap < 10) wrap = 10;
        java.util.Vector lines = new java.util.Vector();
        lines.addElement(Lang.t(Lang.ERROR));
        lines.addElement("");
        String rest = errorText;
        while (rest.length() > wrap) {
            lines.addElement(rest.substring(0, wrap));
            rest = rest.substring(wrap);
        }
        lines.addElement(rest);
        lines.addElement("");
        lines.addElement(Lang.t(Lang.SCROLL));
        lines.addElement(Lang.t(Lang.PROXY_KEY));
        String[] arr = new String[lines.size()];
        lines.copyInto(arr);
        drawDialog(g, w, h, Lang.t(Lang.ERROR), arr);
    }

    private void drawAbout(Graphics g, int w, int h) {
        String[] lines = {
            new StringBuffer("DSAT2ME ").append(Version.VERSION).toString(),
            "",
            Lang.t(Lang.VIEWER),
            Lang.t(Lang.IMAGERY),
            "CPTEC-INPE (Brazil).",
            Lang.t(Lang.BOUNDARIES),
            "Font: Dogica Pixel,",
            "",
            "R. Mocci.",
            "",
            Lang.t(Lang.AUTHOR),
            "Lucas Gabriel",
            "(lucmsilva)",
            Lang.t(Lang.LICENSE),
            "github.com/lucmsilva651/",
            "DSAT2ME",
            "",
            Lang.t(Lang.ARROWS_PAN),
            Lang.t(Lang.ZOOM_KEYS),
            Lang.t(Lang.HOME_KEYS),
            "",
            Lang.t(Lang.ANY_KEY)
        };
        drawDialog(g, w, h, Lang.t(Lang.ABOUT), lines);
    }

    private int projX(int lonE6) {
        return (int) ((lonE6 - ORIGIN_LON_E6) / viewResE6 - viewLeftPx);
    }
    private int projY(int latE6, int h) {
        return h - (int) ((latE6 - BOTTOM_LAT_E6) / viewResE6 - viewBottomPy);
    }
    private void drawPolys(Graphics g, int[] flat, int w, int h) {
        int rings = flat[0];
        int idx = 1;
        for (int i = 0; i < rings; i++) {
            int points = flat[idx++];
            int px = projX(flat[idx]); int py = projY(flat[idx + 1], h);
            idx += 2;
            for (int j = 1; j < points; j++) {
                int x = projX(flat[idx]); int y = projY(flat[idx + 1], h);
                idx += 2;
                if ((px >= -50 && px < w + 50 && py >= -50 && py < h + 50)
                        || (x >= -50 && x < w + 50 && y >= -50 && y < h + 50)) {
                    g.drawLine(px, py, x, y);
                }
                px = x; py = y;
            }
        }
    }

    private void drawOutlines(Graphics g, int w, int h) {
        // lat/lon grid every 10 degrees, like DSAT reference grid
        g.setColor(0x2A4A5E);
        for (int lon = -100; lon <= -20; lon += 10) {
            int x = projX(lon * 1000000);
            if (x >= 0 && x < w) g.drawLine(x, 0, x, h);
        }
        for (int lat = -60; lat <= 20; lat += 10) {
            int y = projY(lat * 1000000, h);
            if (y >= 0 && y < h) g.drawLine(0, y, w, y);
        }
        g.setColor(0x99DDEE);
        drawPolys(g, Outlines.group(Outlines.COUNTRIES), w, h);
        g.setColor(0x66CCFF);
        drawPolys(g, Outlines.group(Outlines.STATES), w, h);
        if (zoom >= 5) {
            g.setColor(0x3388AA);
            drawPolys(g, Outlines.group(Outlines.MUNICIPALITIES), w, h);
        }
    }
    private void drawCities(Graphics g, int w, int h) {
        for (int i = 0; i < Cities.NAMES.length; i++) {
            boolean vale = i < 10;
            if (vale && zoom < 4) continue;
            if (!vale && zoom > 5) continue;
            int x = projX(Cities.LON_E6[i]);
            int y = projY(Cities.LAT_E6[i], h);
            if (x < 0 || x >= w || y < 0 || y >= h) continue;
            g.setColor(0xFFDD33);
            g.fillArc(x - 2, y - 2, 5, 5, 0, 360);
            String name = Cities.NAMES[i];
            int nl = name.indexOf('\n');
            if (nl >= 0) {
                BitmapFont.drawShadowed(g, name.substring(0, nl), x + 4, y - 8);
                BitmapFont.drawShadowed(g, name.substring(nl + 1), x + 4, y + 2);
            } else {
                BitmapFont.drawShadowed(g, name, x + 4, y - 4);
            }
        }
    }

    /**
     * Fetch a tile with in-memory cache. If the current timestamp is
     * not complete on the server yet, step back 10 minutes at a time
     * (max 6) and pin the timestamp that worked.
     */
    private byte[] fetchTile(int tx, int ty) {
        for (int back = 0; back <= 6; back++) {
            String ts = shiftTimestamp(timestamp, -10 * back);
            String key = new StringBuffer(ts).append('/').append(zoom).append('/').append(tx).append('/').append(ty).toString();
            byte[] hit = (byte[]) cache.get(key);
            if (hit != null) {
                if (back > 0) timestamp = ts;
                return hit;
            }
byte[] data = httpGet(new StringBuffer(base)
                .append(PRODUCTS[product]).append('/').append(key)
                .append(".png").toString());
            if (data != null) {
                if (back > 0) timestamp = ts;
                putCache(key, data);
                return data;
            }
            // A missing tile may exist in an older timestamp (the
            // newest set is often incomplete at the edges), so always
            // step back before giving up on it.
        }
        return null;
    }

    private void putCache(String key, byte[] data) {
        cache.put(key, data);
    }

    private byte[] httpGet(String url) {
        HttpConnection conn = null;
        InputStream in = null;
        try {
            conn = (HttpConnection) Connector.open(url);
            conn.setRequestProperty("User-Agent", Version.USER_AGENT);
            int code = conn.getResponseCode();
            if (code != HttpConnection.HTTP_OK) {
                lastError = new StringBuffer("HTTP ").append(code).toString();
                return null;
            }
            in = conn.openInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            lastError = t.toString();
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable t) { }
            try { if (conn != null) conn.close(); } catch (Throwable t) { }
        }
    }

    // ---------- tempo (UTC, passos de 10 min) ----------

    private static String recentTimestamp(int minutesAgo) {
        long t = System.currentTimeMillis() - minutesAgo * 60000L;
        t = (t / 600000L) * 600000L; // floor to 10 minutes
        return formatUtc(t);
    }

    private static String shiftTimestamp(String ts, int minutes) {
        // ts = YYYYMMDDHHMM; Calendar math avoids day-boundary errors
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("GMT"));
        c.set(Calendar.YEAR, Integer.parseInt(ts.substring(0, 4)));
        c.set(Calendar.MONTH, Integer.parseInt(ts.substring(4, 6)) - 1);
        c.set(Calendar.DAY_OF_MONTH, Integer.parseInt(ts.substring(6, 8)));
        c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(ts.substring(8, 10)));
        c.set(Calendar.MINUTE, Integer.parseInt(ts.substring(10, 12)));
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return formatUtc(c.getTime().getTime() + minutes * 60000L);
    }

    private static String formatUtc(long millis) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("GMT"));
        c.setTime(new java.util.Date(millis));
        StringBuffer sb = new StringBuffer(12);
        append2(sb, c.get(Calendar.YEAR), 4);
        append2(sb, c.get(Calendar.MONTH) + 1, 2);
        append2(sb, c.get(Calendar.DAY_OF_MONTH), 2);
        append2(sb, c.get(Calendar.HOUR_OF_DAY), 2);
        append2(sb, c.get(Calendar.MINUTE), 2);
        return sb.toString();
    }

    private static void append2(StringBuffer sb, int v, int width) {
        String s = Integer.toString(v);
        for (int i = s.length(); i < width; i++) sb.append('0');
        sb.append(s);
    }
}
