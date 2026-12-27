package dev.achievement.app.platform;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Lets a second launch ask the primary instance to show its main window. It
 * binds only to the loopback interface; the lock file still enforces the
 * single-instance rule.
 */
public final class ShowRequestServer implements AutoCloseable {
    private static final long SIGNAL_TIMEOUT_NANOS = 3_000_000_000L;

    private final Path portFile;
    private final Runnable onShow;
    private final ServerSocket serverSocket;
    private final Thread listenerThread;
    private volatile boolean closed;

    private ShowRequestServer(Path portFile, Runnable onShow, ServerSocket serverSocket) {
        this.portFile = portFile;
        this.onShow = onShow;
        this.serverSocket = serverSocket;
        this.listenerThread = new Thread(this::acceptLoop, "achievement-single-instance");
        this.listenerThread.setDaemon(true);
    }

    public static ShowRequestServer start(Path portFile, Runnable onShow) throws IOException {
        if (portFile.getParent() != null) {
            Files.createDirectories(portFile.getParent());
        }
        ServerSocket server = new ServerSocket(0, 32, InetAddress.getLoopbackAddress());
        try {
            Files.writeString(
                    portFile,
                    Integer.toString(server.getLocalPort()),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
            );
        } catch (IOException error) {
            server.close();
            throw error;
        }
        ShowRequestServer result = new ShowRequestServer(portFile, onShow, server);
        result.listenerThread.start();
        PlatformLog.log("SINGLE_INSTANCE_SHOW_SERVER port=" + server.getLocalPort());
        return result;
    }

    /** @return true when an existing primary accepted the show request */
    public static boolean signalShow(Path portFile) {
        long deadline = System.nanoTime() + SIGNAL_TIMEOUT_NANOS;
        IOException lastError = null;
        while (System.nanoTime() < deadline) {
            try {
                if (Files.exists(portFile)) {
                    String text = Files.readString(portFile, StandardCharsets.UTF_8).trim();
                    if (!text.isEmpty()) {
                        int port = Integer.parseInt(text);
                        try (Socket socket = new Socket()) {
                            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 750);
                            socket.setSoTimeout(1_000);
                            OutputStream out = socket.getOutputStream();
                            out.write("show\n".getBytes(StandardCharsets.UTF_8));
                            out.flush();
                            return true;
                        }
                    }
                }
            } catch (IOException | NumberFormatException error) {
                lastError = error instanceof IOException io ? io : new IOException(error);
            }
            try {
                Thread.sleep(60L);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        PlatformLog.log("SINGLE_INSTANCE_SIGNAL_FAILED"
                + (lastError == null ? "" : " " + lastError));
        return false;
    }

    private void acceptLoop() {
        while (!closed) {
            try (Socket socket = serverSocket.accept()) {
                socket.setSoTimeout(1_500);
                InputStream in = socket.getInputStream();
                byte[] buffer = new byte[32];
                int read = in.read(buffer);
                if (read > 0) {
                    PlatformLog.log("SINGLE_INSTANCE_SHOW_REQUEST");
                    try {
                        onShow.run();
                        OutputStream out = socket.getOutputStream();
                        out.write("ok\n".getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    } catch (Throwable error) {
                        PlatformLog.log("SINGLE_INSTANCE_SHOW_CALLBACK_FAILED " + error);
                    }
                }
            } catch (SocketException error) {
                if (!closed) {
                    PlatformLog.log("SINGLE_INSTANCE_SERVER_SOCKET " + error);
                }
            } catch (IOException error) {
                if (!closed) {
                    PlatformLog.log("SINGLE_INSTANCE_SERVER_FAILED " + error);
                }
            } catch (Throwable error) {
                if (!closed) {
                    PlatformLog.log("SINGLE_INSTANCE_SERVER_FAILED " + error);
                }
            }
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // The listener is already being shut down.
        }
        try {
            listenerThread.join(1_000);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
        try {
            Files.deleteIfExists(portFile);
        } catch (IOException ignored) {
            // A stale port file only makes the next signal fail cleanly.
        }
        PlatformLog.log("SINGLE_INSTANCE_SHOW_SERVER_CLOSED");
    }
}
