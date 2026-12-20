package javax.microedition.io;
import java.io.IOException;
import java.io.InputStream;
public interface HttpConnection extends Connection {
    int HTTP_OK = 200;
    String POST = "POST";
    void setRequestMethod(String m) throws IOException;
    java.io.OutputStream openOutputStream() throws IOException;
    void setRequestProperty(String key, String value) throws IOException;
    int getResponseCode() throws IOException;
    InputStream openInputStream() throws IOException;
}
