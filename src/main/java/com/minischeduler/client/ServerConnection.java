package com.minischeduler.client;

import com.minischeduler.util.ProtocolCodec;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * 客户端到服务端的一条 TCP 连接：负责建立连接、发送一行请求、读取一行响应。
 */
public class ServerConnection implements Closeable {

    private static final int CONNECT_TIMEOUT_MS = 5000;

    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;

    public ServerConnection(String host, int port) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        } catch (IOException e) {
            s.close();
            throw e;
        }
        this.socket = s;
        this.in = new BufferedInputStream(s.getInputStream());
        this.out = s.getOutputStream();
    }

    /**
     * 发送一条请求并读取对应的响应（同步阻塞，一条连接同一时刻只处理一条请求）。
     */
    public ProtocolCodec.Response send(ProtocolCodec.Request request) throws IOException {
        String line = ProtocolCodec.encodeRequest(request.getCommand(), request.getParams());
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        return ProtocolCodec.parseResponse(in);
    }

    /** 发送 QUIT：服务端不返回响应，直接关闭连接。 */
    public void sendQuit() throws IOException {
        out.write("QUIT\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
