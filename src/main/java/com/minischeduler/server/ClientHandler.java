package com.minischeduler.server;

import com.minischeduler.exception.BizException;
import com.minischeduler.util.ProtocolCodec;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * 客户端连接处理器：每个 TCP 连接对应一个 ClientHandler，运行在 client 线程池中。
 *
 * <p>单线程循环读取一行请求 → 交给 CommandDispatcher → 写回响应；
 * 连接断开、QUIT 或协议帧超长时结束循环并关闭 Socket。
 */
public class ClientHandler implements Runnable {

    private final Socket socket;
    private final CommandDispatcher dispatcher;

    public ClientHandler(Socket socket, CommandDispatcher dispatcher) {
        this.socket = socket;
        this.dispatcher = dispatcher;
    }

    @Override
    public void run() {
        String remote = String.valueOf(socket.getRemoteSocketAddress());
        try (Socket s = socket;
             InputStream in = new BufferedInputStream(s.getInputStream());
             OutputStream out = s.getOutputStream()) {
            Session session = new Session();
            while (true) {
                String line;
                try {
                    line = ProtocolCodec.readLine(in);
                } catch (IOException e) {
                    System.err.println("[连接] " + remote + " 协议读取失败: " + e.getMessage());
                    break;
                }
                if (line == null) {
                    break;      // 客户端关闭连接
                }
                if (line.isBlank()) {
                    continue;
                }
                ProtocolCodec.Request request;
                try {
                    request = ProtocolCodec.parseRequest(line);
                } catch (BizException e) {
                    writeResponse(out, ProtocolCodec.Response.err(e.getCode(), e.getMessage()));
                    continue;
                }
                if ("QUIT".equals(request.getCommand())) {
                    break;      // QUIT 不回包，直接关闭连接
                }
                ProtocolCodec.Response response;
                try {
                    response = dispatcher.dispatch(session, request);
                } catch (BizException e) {
                    response = ProtocolCodec.Response.err(e.getCode(), e.getMessage());
                } catch (Exception e) {
                    // 未预期异常只记录在服务端，不把堆栈返回给客户端
                    System.err.println("[连接] " + remote + " 处理 " + request.getCommand() + " 异常:");
                    e.printStackTrace();
                    response = ProtocolCodec.Response.err(500, "服务内部错误");
                }
                writeResponse(out, response);
            }
        } catch (IOException e) {
            System.err.println("[连接] " + remote + " 连接异常: " + e.getMessage());
        }
    }

    private static void writeResponse(OutputStream out, ProtocolCodec.Response response) throws IOException {
        out.write(ProtocolCodec.encodeResponse(response).getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
