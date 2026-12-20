package com.lucmsilva.dsat2me;

import javax.microedition.midlet.MIDlet;
import javax.microedition.lcdui.Display;

public class DsatMidlet extends MIDlet {
    private MapCanvas canvas;

    public void startApp() {
        if (canvas == null) {
            canvas = new MapCanvas(this);
        }
        Display.getDisplay(this).setCurrent(canvas);
        canvas.start();
    }

    public void pauseApp() {
    }

    public void destroyApp(boolean unconditional) {
        if (canvas != null) {
            canvas.stop();
        }
    }

    void exit() {
        destroyApp(true);
        notifyDestroyed();
    }
}
