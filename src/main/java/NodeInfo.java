package main.java;
import java.io.Serializable;


public class NodeInfo implements Serializable {
    public int id;
    public String ip;
    public int port;

    public NodeInfo(int id, String ip, int port) {
        this.id = id;
        this.ip = ip;
        this.port = port;
    }
}
