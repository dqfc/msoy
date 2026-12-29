//
// $Id$

package com.threerings.msoy.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.Semaphore;

import com.google.common.base.Charsets;
import com.google.common.collect.Maps;

import org.apache.commons.codec.binary.Base64;

import static com.threerings.msoy.Log.log;

/**
 * Lets web browsers talk to the world server. The Flash client speaks its protocol over a plain
 * socket, which browsers do not offer. When the client runs in Ruffle, its socket is carried over a
 * WebSocket instead; this class accepts those and relays the bytes to the world server's port.
 *
 * <p> The destination is fixed by our configuration and never taken from the browser, so this
 * cannot be used to reach anything else. Each connection uses two threads. </p>
 */
public class WebSocketBridge
{
    /**
     * Creates a bridge that listens on <code>port</code> and relays to <code>targetPort</code> on
     * this machine.
     */
    public WebSocketBridge (int port, int targetPort)
    {
        _port = port;
        _targetPort = targetPort;
    }

    /**
     * Binds our port and starts accepting connections.
     */
    public void start ()
        throws IOException
    {
        _listener = new ServerSocket();
        _listener.setReuseAddress(true);
        _listener.bind(new InetSocketAddress(_port));
        spawn("WebSocketBridge", new Runnable() {
            public void run () {
                acceptConnections();
            }
        });
        log.info("WebSocket bridge listening on port " + _port + ".");
    }

    /**
     * Stops accepting connections.
     */
    public void shutdown ()
    {
        close(_listener);
    }

    protected void acceptConnections ()
    {
        while (!_listener.isClosed()) {
            final Socket socket;
            try {
                socket = _listener.accept();
            } catch (IOException ioe) {
                if (!_listener.isClosed()) {
                    log.warning("Failed to accept WebSocket connection", "error", ioe);
                    try {
                        Thread.sleep(100L); // don't spin if we're out of file descriptors
                    } catch (InterruptedException ie) {
                        return;
                    }
                }
                continue;
            }
            if (!_slots.tryAcquire()) {
                log.warning("Too many WebSocket connections, rejecting", "max", MAX_CONNECTIONS);
                close(socket);
                continue;
            }
            try {
                spawn("WebSocketBridge-in", new Runnable() {
                    public void run () {
                        try {
                            handle(socket);
                        } catch (IOException ioe) {
                            // the other end went away, or sent us rubbish; either way, we're done
                        } finally {
                            close(socket);
                            _slots.release();
                        }
                    }
                });
            } catch (OutOfMemoryError oome) { // could not create a thread
                close(socket);
                _slots.release();
            }
        }
    }

    protected void handle (final Socket browser)
        throws IOException
    {
        browser.setTcpNoDelay(true);
        browser.setSoTimeout(HANDSHAKE_TIMEOUT);
        DataInputStream in = new DataInputStream(new BufferedInputStream(browser.getInputStream()));
        final OutputStream out = new BufferedOutputStream(browser.getOutputStream());
        if (!handshake(in, out)) {
            return;
        }
        // the world protocol has its own pings, so an idle connection is a dead one
        browser.setSoTimeout(IDLE_TIMEOUT);

        final Socket world = new Socket("127.0.0.1", _targetPort);
        try {
            world.setTcpNoDelay(true);
            spawn("WebSocketBridge-out", new Runnable() {
                public void run () {
                    try {
                        relayToBrowser(world.getInputStream(), out);
                    } catch (IOException ioe) {
                        // fall through and close everything
                    } finally {
                        close(world);
                        close(browser);
                    }
                }
            });
            relayToWorld(in, world.getOutputStream(), out);
        } finally {
            close(world);
        }
    }

    /**
     * Reads the HTTP request that opens a WebSocket, and accepts or rejects it.
     */
    protected static boolean handshake (InputStream in, OutputStream out)
        throws IOException
    {
        Map<String, String> headers = Maps.newHashMap();
        int budget = MAX_HEADER_BYTES;
        String line = readLine(in, budget);
        boolean isGet = line.startsWith("GET ");
        while ((line = readLine(in, budget -= line.length() + 1)).length() > 0) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toLowerCase(),
                            line.substring(colon + 1).trim());
            }
        }

        String key = headers.get("sec-websocket-key");
        if (!isGet || key == null || !"websocket".equalsIgnoreCase(headers.get("upgrade"))) {
            write(out, "HTTP/1.1 400 Bad Request\r\nConnection: close\r\n" +
                  "Content-Length: 0\r\n\r\n");
            return false;
        }

        // if the browser offers subprotocols, it will hang up unless we choose one
        String protocols = headers.get("sec-websocket-protocol");
        write(out, "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n" +
              "Connection: Upgrade\r\nSec-WebSocket-Accept: " + acceptKey(key) + "\r\n" +
              (protocols == null ? "" :
               "Sec-WebSocket-Protocol: " + protocols.split(",")[0].trim() + "\r\n") + "\r\n");
        return true;
    }

    /**
     * Computes the proof that we understood the browser's request, per RFC 6455.
     */
    protected static String acceptKey (String key)
        throws IOException
    {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(
                (key + WEBSOCKET_GUID).getBytes(Charsets.US_ASCII));
            return new String(Base64.encodeBase64(hash), Charsets.US_ASCII);
        } catch (java.security.NoSuchAlgorithmException nsae) {
            throw new IOException("SHA-1 is unavailable");
        }
    }

    /**
     * Unwraps frames sent by the browser and passes their contents to the world server.
     */
    protected static void relayToWorld (DataInputStream in, OutputStream world, OutputStream out)
        throws IOException
    {
        byte[] buffer = new byte[BUFFER_SIZE];
        byte[] mask = new byte[4];
        while (true) {
            int opcode = in.readUnsignedByte() & 0x0F;
            int second = in.readUnsignedByte();
            if ((second & 0x80) == 0) {
                throw new IOException("Browsers must mask their frames");
            }
            long length = second & 0x7F;
            if (length == 126) {
                length = in.readUnsignedShort();
            } else if (length == 127) {
                length = in.readLong();
            }
            if (length < 0 || (opcode >= OP_CLOSE && length > 125)) {
                throw new IOException("Invalid frame length");
            }
            in.readFully(mask);

            ByteArrayOutputStream control =
                (opcode >= OP_CLOSE) ? new ByteArrayOutputStream() : null;
            int offset = 0;
            while (length > 0) {
                int count = in.read(buffer, 0, (int)Math.min(buffer.length, length));
                if (count < 0) {
                    throw new EOFException();
                }
                for (int ii = 0; ii < count; ii++) {
                    buffer[ii] ^= mask[(offset + ii) & 3];
                }
                offset = (offset + count) & 3;
                length -= count;
                (control != null ? control : world).write(buffer, 0, count);
            }
            world.flush();

            if (opcode == OP_CLOSE) {
                writeFrame(out, OP_CLOSE, control.toByteArray(), control.size());
                return;
            } else if (opcode == OP_PING) {
                writeFrame(out, OP_PONG, control.toByteArray(), control.size());
            }
        }
    }

    /**
     * Wraps bytes sent by the world server into frames and passes them to the browser.
     */
    protected static void relayToBrowser (InputStream world, OutputStream out)
        throws IOException
    {
        byte[] buffer = new byte[BUFFER_SIZE];
        int count;
        while ((count = world.read(buffer)) >= 0) {
            writeFrame(out, OP_BINARY, buffer, count);
        }
        writeFrame(out, OP_CLOSE, new byte[0], 0);
    }

    protected static void writeFrame (OutputStream out, int opcode, byte[] data, int length)
        throws IOException
    {
        // both of our threads write frames, and they must not be interleaved
        synchronized (out) {
            out.write(0x80 | opcode);
            if (length < 126) {
                out.write(length);
            } else { // our buffers are always small enough for a 16 bit length
                out.write(126);
                out.write(length >> 8);
                out.write(length);
            }
            out.write(data, 0, length);
            out.flush();
        }
    }

    protected static String readLine (InputStream in, int limit)
        throws IOException
    {
        StringBuilder line = new StringBuilder();
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0) {
                throw new EOFException();
            } else if (line.length() >= limit) {
                throw new IOException("Request too large");
            } else if (c != '\r') {
                line.append((char)c);
            }
        }
        return line.toString();
    }

    protected static void write (OutputStream out, String text)
        throws IOException
    {
        out.write(text.getBytes(Charsets.US_ASCII));
        out.flush();
    }

    protected static void spawn (String name, Runnable task)
    {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    protected static void close (Closeable closeable)
    {
        try {
            closeable.close();
        } catch (IOException ioe) {
            // nothing useful to be done
        }
    }

    protected final int _port, _targetPort;
    protected final Semaphore _slots = new Semaphore(MAX_CONNECTIONS);
    protected ServerSocket _listener;

    protected static final int OP_BINARY = 2;
    protected static final int OP_CLOSE = 8;
    protected static final int OP_PING = 9;
    protected static final int OP_PONG = 10;

    protected static final int MAX_CONNECTIONS = 500;
    protected static final int MAX_HEADER_BYTES = 16 * 1024;
    protected static final int BUFFER_SIZE = 16 * 1024;
    protected static final int HANDSHAKE_TIMEOUT = 10 * 1000;
    protected static final int IDLE_TIMEOUT = 5 * 60 * 1000;

    protected static final String WEBSOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
}
