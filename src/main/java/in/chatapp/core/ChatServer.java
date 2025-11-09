package in.chatapp.core;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * ChatServer - multithreaded server that accepts client sockets
 * Protocol lines:
 *  JOIN|username
 *  MSG|to|text     (to = ALL or specific username)
 *  LIST|
 *  QUIT|
 *
 * Server sends:
 *  USERLIST|u1,u2,u3
 *  MSG|from|to|text
 *  INFO|text
 */
public class ChatServer {
    private final int port;
    private final ServerSocket serverSocket;
    // username -> ClientHandler
    private final ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();
    private final File logDir;

    public ChatServer(int port) throws IOException {
        this.port = port;
        this.serverSocket = new ServerSocket(port);
        this.logDir = new File("data/messages");
        if (!logDir.exists()) logDir.mkdirs();
        System.out.println("ChatServer listening on port " + port);
    }

    public void start() {
        try {
            while (true) {
                Socket s = serverSocket.accept();
                // handle in new thread
                new Thread(new ClientHandler(s)).start();
            }
        } catch (IOException e) {
            System.err.println("Server accept error: " + e.getMessage());
        }
    }

    private void broadcastUserList() {
        String users = String.join(",", clients.keySet());
        String line = "USERLIST|" + users;
        clients.values().forEach(ch -> ch.sendLine(line));
    }

    private void broadcastToAll(String from, String text) {
        String out = String.format("MSG|%s|ALL|%s", from, escape(text));
        clients.values().forEach(ch -> ch.sendLine(out));
        logMessage("ALL", from, text);
    }

    private void sendPrivate(String from, String to, String text) {
        ClientHandler dest = clients.get(to);
        if (dest != null) {
            String out = String.format("MSG|%s|%s|%s", from, to, escape(text));
            dest.sendLine(out);
            // send a copy back to sender (so sender sees it)
            ClientHandler src = clients.get(from);
            if (src != null) src.sendLine(out);
            logMessage(to, from, text);
        } else {
            ClientHandler src = clients.get(from);
            if (src != null) src.sendLine("INFO|User '" + to + "' not online.");
        }
    }

    private synchronized void logMessage(String target, String from, String text) {
        // log into XML file per target (ALL or username)
        try {
            File f = new File(logDir, target + ".xml");
            // if file not exists create basic structure
            if (!f.exists()) {
                try (PrintWriter pw = new PrintWriter(new FileWriter(f))) {
                    pw.println("<messages>");
                    pw.println("</messages>");
                }
            }
            // append message before closing tag
            List<String> lines = new ArrayList<>();
            try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                String l;
                while ((l = br.readLine()) != null) lines.add(l);
            }
            // remove last line (</messages>)
            if (!lines.isEmpty() && lines.get(lines.size() - 1).trim().equals("</messages>")) {
                lines.remove(lines.size() - 1);
            }
            String ts = new Date().toString();
            String entry = String.format("  <message from=\"%s\" ts=\"%s\">%s</message>", escapeXml(from), escapeXml(ts), escapeXml(text));
            lines.add(entry);
            lines.add("</messages>");
            try (PrintWriter pw = new PrintWriter(new FileWriter(f))) {
                for (String ln : lines) pw.println(ln);
            }
        } catch (IOException e) {
            System.err.println("Logging failed: " + e.getMessage());
        }
    }

    private static String escape(String s) {
        return s.replace("\n", "\\n");
    }
    private static String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }

    private class ClientHandler implements Runnable {
        private final Socket socket;
        private String username;
        private BufferedReader in;
        private PrintWriter out;
        private volatile boolean running = true;

        ClientHandler(Socket s) {
            this.socket = s;
        }

        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);

                sendLine("INFO|Welcome! Send JOIN|yourname to begin.");

                String line;
                while (running && (line = in.readLine()) != null) {
                    if (line.trim().isEmpty()) continue;
                    // parse
                    String[] parts = line.split("\\|", 3);
                    String cmd = parts[0];
                    if ("JOIN".equals(cmd)) {
                        if (parts.length < 2) { sendLine("INFO|Invalid JOIN"); continue; }
                        String desired = parts[1].trim();
                        if (desired.isEmpty()) { sendLine("INFO|Empty username not allowed"); continue; }
                        if (clients.containsKey(desired)) {
                            sendLine("INFO|Username already in use");
                            continue;
                        }
                        username = desired;
                        clients.put(username, this);
                        sendLine("INFO|Joined as " + username);
                        broadcastUserList();
                        System.out.println("User joined: " + username);
                    } else if ("MSG".equals(cmd)) {
                        // MSG|to|text
                        if (parts.length < 3) { sendLine("INFO|Invalid MSG"); continue; }
                        String to = parts[1];
                        String text = parts[2];
                        if (to.equalsIgnoreCase("ALL")) {
                            broadcastToAll(username, text);
                        } else {
                            sendPrivate(username, to, text);
                        }
                    } else if ("LIST".equals(cmd)) {
                        // send current userlist
                        String users = String.join(",", clients.keySet());
                        sendLine("USERLIST|" + users);
                    } else if ("QUIT".equals(cmd)) {
                        closeConnection();
                    } else {
                        sendLine("INFO|Unknown command: " + cmd);
                    }
                }
            } catch (IOException e) {
                // connection error
            } finally {
                closeConnection();
            }
        }

        void sendLine(String s) {
            try {
                out.println(s);
            } catch (Exception e) { /* ignore */ }
        }

        void closeConnection() {
            if (!running) return;
            running = false;
            try {
                if (username != null) {
                    clients.remove(username);
                    System.out.println("User left: " + username);
                    broadcastUserList();
                }
                socket.close();
            } catch (IOException e) {
                // ignore
            }
        }
    }

    public static void main(String[] args) throws Exception {
        int port = 9090;
        if (args.length >= 1) {
            try { port = Integer.parseInt(args[0]); } catch(Exception ignore) {}
        }
        ChatServer server = new ChatServer(port);
        server.start();
    }
}
