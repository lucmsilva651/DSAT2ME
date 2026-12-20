package java.io;
public abstract class InputStream {
    public abstract int read() throws IOException;
    public void close() throws IOException { }
}
