package com.gathin.tvhome;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A short-lived page on the home network for adding a family member, or changing one, from a phone: typing names
 * and dates with a TV remote is no fun. The same safeguards as the photo and backup pages: a random token in the
 * address, a ten-minute session, bound to the TV's own network address, a few clients at a time. What is sent
 * stays on the TV: nothing goes past the home network.
 */
public final class FamilyFormServer {
    private static final String TAG = "TvHome.Family";
    private static final long SESSION_MS = 10L * 60L * 1000L;
    private static final int MAX_ACTIVE_CLIENTS = 4;
    private static final long MAX_BODY = 4096;

    /** Runs on the server's thread once a member was saved. */
    public interface Listener { void onSaved(Family.Member member); }

    private final Context context;
    private final String memberId;
    private final Listener listener;
    private final String token = UUID.randomUUID().toString().replace("-", "");
    private final long expiresAt = SystemClock.elapsedRealtime() + SESSION_MS;
    private final Set<Socket> activeClients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger activeClientCount = new AtomicInteger(0);
    private ServerSocket server;
    private Thread thread;
    private volatile boolean running;
    private int port;
    private String boundIp;

    /** @param memberId the member to change, or null to add one */
    public FamilyFormServer(Context context, String memberId, Listener listener) {
        this.context = context.getApplicationContext();
        this.memberId = memberId;
        this.listener = listener;
    }

    public String getUrl() {
        return boundIp == null || port <= 0 ? null : "http://" + boundIp + ":" + port + "/keluarga/" + token;
    }

    static boolean isPagePath(String path, String token) {
        return path != null && token != null && path.equals("/keluarga/" + token);
    }

    static boolean isSavePath(String path, String token) {
        return path != null && token != null && path.equals("/keluarga-save/" + token);
    }

    public synchronized boolean start() {
        if (running) return true;
        try {
            boundIp = LocalNetworkAddress.getActiveLanIpv4(context);
            if (boundIp == null || boundIp.trim().isEmpty() || "127.0.0.1".equals(boundIp)) return false;
            InetAddress bindAddress = InetAddress.getByName(boundIp);
            for (int candidate : new int[]{8095, 8096, 8097, 0}) {
                try {
                    server = new ServerSocket();
                    server.setReuseAddress(true);
                    server.bind(new InetSocketAddress(bindAddress, candidate));
                    server.setSoTimeout(10000);
                    port = server.getLocalPort();
                    break;
                } catch (Exception e) {
                    try { if (server != null) server.close(); } catch (Exception ignored) {}
                    server = null;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Cannot bind the family page to the local network", e);
            server = null;
        }
        if (server == null) return false;
        running = true;
        final ServerSocket listening = server;
        thread = new Thread(() -> {
            while (running && !listening.isClosed()) {
                try {
                    Socket client = listening.accept();
                    if (activeClientCount.incrementAndGet() > MAX_ACTIVE_CLIENTS) {
                        activeClientCount.decrementAndGet();
                        try { respond(client.getOutputStream(), 503, "text/plain", text(R.string.family_error_busy)); } catch (Exception ignored) {}
                        try { client.close(); } catch (Exception ignored) {}
                        continue;
                    }
                    activeClients.add(client);
                    Thread worker = new Thread(() -> handle(client), "family-form-client");
                    worker.setDaemon(true);
                    worker.start();
                } catch (SocketTimeoutException timeout) {
                    if (SystemClock.elapsedRealtime() >= expiresAt) {
                        stop();
                        break;
                    }
                } catch (Exception e) {
                    if (running) Log.w(TAG, "Accept failed", e);
                }
            }
        }, "family-form-server");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        if (thread != null) thread.interrupt();
        thread = null;
        for (Socket client : activeClients) {
            try { client.close(); } catch (Exception ignored) {}
        }
        activeClients.clear();
        activeClientCount.set(0);
        server = null;
        boundIp = null;
        port = 0;
    }

    private void handle(Socket socket) {
        try (Socket client = socket) {
            long deadline = Math.min(expiresAt, SystemClock.elapsedRealtime() + 60_000L);
            InputStream in = new UploadDeadlineInputStream(client.getInputStream(), client, deadline, 15_000);
            OutputStream out = client.getOutputStream();
            ByteArrayOutputStream header = new ByteArrayOutputStream();
            int state = 0, value;
            boolean complete = false;
            while ((value = in.read()) != -1) {
                header.write(value);
                if (header.size() > 8192) { respond(out, 431, "text/plain", text(R.string.family_error_request)); return; }
                if ((state == 0 && value == 13) || (state == 2 && value == 13)) state++;
                else if ((state == 1 && value == 10) || (state == 3 && value == 10)) state++;
                else state = value == 13 ? 1 : 0;
                if (state == 4) { complete = true; break; }
            }
            String[] lines = header.toString("UTF-8").split("\\r\\n");
            if (!complete || lines.length == 0 || !UploadHttpRequest.hasValidHeaders(lines)) {
                respond(out, 400, "text/plain", text(R.string.family_error_request)); return;
            }
            if (!running || SystemClock.elapsedRealtime() >= expiresAt) {
                respond(out, 410, "text/plain", text(R.string.family_error_expired)); return;
            }
            UploadHttpRequest request = UploadHttpRequest.parse(lines[0]);
            if (request == null) { respond(out, 400, "text/plain", text(R.string.family_error_request)); return; }

            if (isPagePath(request.path, token) && "GET".equals(request.method)) {
                Family.Member editing = Family.get(context, memberId);
                byte[] page = FamilyFormPage.html(LocaleContext.wrap(context), "/keluarga-save/" + token, editing)
                        .getBytes(StandardCharsets.UTF_8);
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Length: " + page.length
                        + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n"
                        + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; "
                        + "connect-src 'self'; img-src data:; base-uri 'none'; form-action 'none'\r\n"
                        + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(page);
                out.flush();
                return;
            }
            if (isSavePath(request.path, token) && "POST".equals(request.method)) {
                if (UploadBodyReader.hasTransferEncoding(lines)) {
                    respond(out, 400, "text/plain", text(R.string.family_error_request)); return;
                }
                long length = UploadBodyReader.parseContentLength(lines, MAX_BODY);
                if (length == -2L) { respond(out, 413, "text/plain", text(R.string.family_error_request)); return; }
                if (length <= 0) { respond(out, 400, "text/plain", text(R.string.family_error_request)); return; }
                byte[] body = new byte[(int) length];
                int read = 0;
                while (read < length) {
                    int n = in.read(body, read, (int) length - read);
                    if (n < 0) break;
                    read += n;
                }
                if (read < length) { respond(out, 400, "text/plain", text(R.string.family_error_request)); return; }
                JSONObject sent;
                try {
                    sent = new JSONObject(new String(body, StandardCharsets.UTF_8));
                } catch (Exception notJson) {
                    sent = null;
                }
                Family.Member member = save(sent);
                if (member == null) { respond(out, 422, "text/plain", text(R.string.family_error_invalid)); return; }
                respond(out, 200, "application/json; charset=UTF-8", "{\"status\":\"ok\"}");
                if (listener != null) listener.onSaved(member);
                return;
            }
            respond(out, 404, "text/plain", text(R.string.family_error_request));
        } catch (Exception e) {
            Log.w(TAG, "Family request failed", e);
        } finally {
            if (activeClients.remove(socket)) activeClientCount.decrementAndGet();
        }
    }

    /** Checks and saves what the phone sent; the member being changed keeps its id, a new one gets its own. */
    Family.Member save(JSONObject sent) {
        if (sent == null) return null;
        try {
            sent.put("id", memberId == null ? "" : memberId);
        } catch (Exception ignored) {
            return null;
        }
        Family.Member member = Family.parse(sent, Calendar.getInstance());
        if (member == null) return null;
        if (memberId == null) member.id = null;
        synchronized (this) {
            return Family.save(context, member) ? member : null;
        }
    }

    /** The session's token; for the tests. */
    String token() {
        return token;
    }

    private String text(int id) {
        return LocaleContext.wrap(context).getString(id);
    }

    private static void respond(OutputStream out, int status, String type, String message) throws Exception {
        String label = status == 200 ? "OK" : status == 400 ? "Bad Request" : status == 404 ? "Not Found"
                : status == 410 ? "Gone" : status == 413 ? "Payload Too Large" : status == 422 ? "Unprocessable Entity"
                : status == 431 ? "Request Header Fields Too Large" : status == 503 ? "Service Unavailable"
                : "Internal Server Error";
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + " " + label + "\r\nContent-Type: " + (type.contains("charset") ? type : type + "; charset=UTF-8")
                + "\r\nContent-Length: " + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }
}
