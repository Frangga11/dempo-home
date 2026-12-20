package com.gathin.tvhome;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A short-lived page on the home network for saving this TV's settings to a phone and putting them back.
 * Same safeguards as the photo uploads: a random token in the address, a ten-minute session, bound to the TV's
 * own network address, a few clients at a time, and one restore per QR code.
 */
public final class SettingsBackupServer {
    private static final String TAG = "TvHome.Backup";
    private static final long SESSION_MS = 10L * 60L * 1000L;
    private static final int MAX_ACTIVE_CLIENTS = 4;

    /** Runs on the server's thread after the settings were written; the TV restarts Home itself. */
    public interface Listener { void onRestored(int settings); }

    private final Context context;
    private final String appVersion;
    private final Listener listener;
    private final String token = UUID.randomUUID().toString().replace("-", "");
    private final long expiresAt = SystemClock.elapsedRealtime() + SESSION_MS;
    private final AtomicBoolean restoreClaimed = new AtomicBoolean(false);
    private final Set<Socket> activeClients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger activeClientCount = new AtomicInteger(0);
    private ServerSocket server;
    private Thread thread;
    private volatile boolean running;
    private int port;
    private String boundIp;

    public SettingsBackupServer(Context context, String appVersion, Listener listener) {
        this.context = context.getApplicationContext();
        this.appVersion = appVersion;
        this.listener = listener;
    }

    public String getUrl() {
        return boundIp == null || port <= 0 ? null : "http://" + boundIp + ":" + port + "/backup/" + token;
    }

    static boolean isPagePath(String path, String token) {
        return path != null && token != null && path.equals("/backup/" + token);
    }

    static boolean isDownloadPath(String path, String token) {
        return path != null && token != null && path.equals("/backup-file/" + token);
    }

    static boolean isRestorePath(String path, String token) {
        return path != null && token != null && path.equals("/backup-restore/" + token);
    }

    public synchronized boolean start() {
        if (running) return true;
        try {
            boundIp = LocalNetworkAddress.getActiveLanIpv4(context);
            if (boundIp == null || boundIp.trim().isEmpty() || "127.0.0.1".equals(boundIp)) return false;
            InetAddress bindAddress = InetAddress.getByName(boundIp);
            for (int candidate : new int[]{8090, 8091, 8092, 0}) {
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
            Log.w(TAG, "Cannot bind the backup page to the local network", e);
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
                        try { respond(client.getOutputStream(), 503, "text/plain", text(R.string.backup_error_busy)); } catch (Exception ignored) {}
                        try { client.close(); } catch (Exception ignored) {}
                        continue;
                    }
                    activeClients.add(client);
                    Thread worker = new Thread(() -> handle(client), "settings-backup-client");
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
        }, "settings-backup-server");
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
        boolean claimed = false, restored = false;
        try (Socket client = socket) {
            long deadline = Math.min(expiresAt, SystemClock.elapsedRealtime() + 60_000L);
            InputStream in = new UploadDeadlineInputStream(client.getInputStream(), client, deadline, 15_000);
            OutputStream out = client.getOutputStream();
            ByteArrayOutputStream header = new ByteArrayOutputStream();
            int state = 0, value;
            boolean complete = false;
            while ((value = in.read()) != -1) {
                header.write(value);
                if (header.size() > 8192) { respond(out, 431, "text/plain", text(R.string.backup_error_request)); return; }
                if ((state == 0 && value == 13) || (state == 2 && value == 13)) state++;
                else if ((state == 1 && value == 10) || (state == 3 && value == 10)) state++;
                else state = value == 13 ? 1 : 0;
                if (state == 4) { complete = true; break; }
            }
            String[] lines = header.toString("UTF-8").split("\\r\\n");
            if (!complete || lines.length == 0 || !UploadHttpRequest.hasValidHeaders(lines)) {
                respond(out, 400, "text/plain", text(R.string.backup_error_request)); return;
            }
            if (!running || SystemClock.elapsedRealtime() >= expiresAt) {
                respond(out, 410, "text/plain", text(R.string.backup_error_expired)); return;
            }
            UploadHttpRequest request = UploadHttpRequest.parse(lines[0]);
            if (request == null) { respond(out, 400, "text/plain", text(R.string.backup_error_request)); return; }

            if (isPagePath(request.path, token) && "GET".equals(request.method)) {
                byte[] page = SettingsBackupPage.html(context, "/backup-file/" + token, "/backup-restore/" + token)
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
            if (isDownloadPath(request.path, token) && "GET".equals(request.method)) {
                byte[] body = SettingsBackup.export(context, appVersion).toString(2).getBytes(StandardCharsets.UTF_8);
                String day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=UTF-8\r\nContent-Length: " + body.length
                        + "\r\nContent-Disposition: attachment; filename=\"Dempo-Home-cadangan-" + day + ".json\""
                        + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(body);
                out.flush();
                return;
            }
            if (isRestorePath(request.path, token) && "POST".equals(request.method)) {
                if (!restoreClaimed.compareAndSet(false, true)) {
                    respond(out, 409, "text/plain", text(R.string.backup_error_used)); return;
                }
                claimed = true;
                if (UploadBodyReader.hasTransferEncoding(lines)) {
                    respond(out, 400, "text/plain", text(R.string.backup_error_request)); return;
                }
                long length = UploadBodyReader.parseContentLength(lines, SettingsBackup.MAX_BYTES);
                if (length == -2L) { respond(out, 413, "text/plain", text(R.string.backup_error_size)); return; }
                if (length <= 0) { respond(out, 400, "text/plain", text(R.string.backup_error_request)); return; }
                File temp = File.createTempFile("backup", ".json", context.getCacheDir());
                try {
                    if (!UploadBodyReader.receiveExactly(in, temp, length, true)) {
                        respond(out, 400, "text/plain", text(R.string.backup_error_incomplete)); return;
                    }
                    String json = new String(java.nio.file.Files.readAllBytes(temp.toPath()), StandardCharsets.UTF_8);
                    JSONObject backup;
                    try {
                        backup = new JSONObject(json);
                    } catch (Exception notJson) {
                        backup = null;
                    }
                    if (!SettingsBackup.isBackup(backup)) {
                        respond(out, 415, "text/plain", text(R.string.backup_error_not_backup)); return;
                    }
                    int written;
                    synchronized (this) {
                        if (!running || SystemClock.elapsedRealtime() >= expiresAt) {
                            respond(out, 410, "text/plain", text(R.string.backup_error_expired)); return;
                        }
                        written = SettingsBackup.restore(context, backup);
                    }
                    if (written < 0) { respond(out, 500, "text/plain", text(R.string.backup_error_restore)); return; }
                    restored = true;
                    respond(out, 200, "application/json; charset=UTF-8", "{\"status\":\"ok\",\"settings\":" + written + "}");
                    if (listener != null) listener.onRestored(written);
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    temp.delete();
                }
                return;
            }
            respond(out, 404, "text/plain", text(R.string.backup_error_request));
        } catch (Exception e) {
            Log.w(TAG, "Backup request failed", e);
        } finally {
            if (claimed && !restored) restoreClaimed.set(false);
            if (activeClients.remove(socket)) activeClientCount.decrementAndGet();
        }
    }

    private String text(int id) {
        return LocaleContext.wrap(context).getString(id);
    }

    private static void respond(OutputStream out, int status, String type, String message) throws Exception {
        String label = status == 200 ? "OK" : status == 400 ? "Bad Request" : status == 404 ? "Not Found"
                : status == 409 ? "Conflict" : status == 410 ? "Gone" : status == 413 ? "Payload Too Large"
                : status == 415 ? "Unsupported Media Type" : status == 431 ? "Request Header Fields Too Large"
                : status == 503 ? "Service Unavailable" : "Internal Server Error";
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + " " + label + "\r\nContent-Type: " + (type.contains("charset") ? type : type + "; charset=UTF-8")
                + "\r\nContent-Length: " + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }
}
