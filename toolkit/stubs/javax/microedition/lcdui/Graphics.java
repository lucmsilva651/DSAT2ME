package javax.microedition.lcdui;
public class Graphics {
    public static final int TOP = 16, LEFT = 4;
    public void setColor(int rgb) {}
    public void fillRect(int x, int y, int w, int h) {}
    public void drawImage(Image img, int x, int y, int anchor) {}
    public void drawLine(int x1,int y1,int x2,int y2) {}
    public void fillArc(int x,int y,int w,int h,int a,int b) {}
    public void drawRect(int x,int y,int w,int h) {}
    public void drawRegion(Image s,int sx,int sy,int w,int h,int t,int x,int y,int a) {}
    public void setClip(int x,int y,int w,int h) {}
    public void translate(int x,int y) {}
    public void drawString(String s, int x, int y, int anchor) {}
}
