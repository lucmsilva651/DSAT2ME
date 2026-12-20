package java.io;
public abstract class OutputStream {
    public abstract void write(int b) throws IOException;
    public void write(byte[] b) throws IOException { }
    public void close() throws IOException { }
}
