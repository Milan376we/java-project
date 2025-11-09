package in.chatapp.core;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.util.*;

/**
 * ChatClientGUI - simple Swing client
 * Usage: run this class (multiple times to simulate multiple users)
 */
public class ChatClientGUI {
    private JFrame frame;
    private JTextArea chatArea;
    private JTextField msgField;
    private JList<String> userList;
    private DefaultListModel<String> userListModel;
    private JButton sendButton;
    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private String username;
    private final String host;
    private final int port;

    public ChatClientGUI(String host, int port) {
        this.host = host; this.port = port;
        SwingUtilities.invokeLater(this::createAndShowGui);
    }

    private void createAndShowGui() {
        frame = new JFrame("PureChat - Not connected");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(760, 520);
        frame.setLayout(new BorderLayout(8,8));
        frame.getRootPane().setBorder(new EmptyBorder(8,8,8,8));

        // top panel: login
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JTextField nameField = new JTextField(12);
        JButton connectBtn = new JButton("Connect");
        top.add(new JLabel("Username:"));
        top.add(nameField);
        top.add(connectBtn);

        frame.add(top, BorderLayout.NORTH);

        // center: chat area and users
        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        JScrollPane chatScroll = new JScrollPane(chatArea);

        userListModel = new DefaultListModel<>();
        userList = new JList<>(userListModel);
        userList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        userList.setFixedCellWidth(140);
        JScrollPane userScroll = new JScrollPane(userList);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, chatScroll, userScroll);
        split.setDividerLocation(560);
        frame.add(split, BorderLayout.CENTER);

        // bottom: message area
        JPanel bottom = new JPanel(new BorderLayout(6,6));
        msgField = new JTextField();
        sendButton = new JButton("Send (ALL)");
        bottom.add(msgField, BorderLayout.CENTER);
        bottom.add(sendButton, BorderLayout.EAST);
        frame.add(bottom, BorderLayout.SOUTH);

        // actions
        connectBtn.addActionListener(e -> {
            String name = nameField.getText().trim();
            if (name.isEmpty()) { JOptionPane.showMessageDialog(frame, "Enter username"); return; }
            if (connectToServer(name)) {
                username = name;
                frame.setTitle("PureChat - " + username + " @ " + host + ":" + port);
                connectBtn.setEnabled(false);
                nameField.setEnabled(false);
                sendButton.setEnabled(true);
                msgField.requestFocus();
            }
        });

        sendButton.addActionListener(e -> sendMessage());
        msgField.addActionListener(e -> sendMessage());

        userList.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    String sel = userList.getSelectedValue();
                    if (sel != null) {
                        JOptionPane.showMessageDialog(frame, "Double-clicked user: " + sel);
                    }
                }
            }
        });

        // disable send until connected
        sendButton.setEnabled(false);

        frame.setVisible(true);
    }

    private boolean connectToServer(String name) {
        try {
            socket = new Socket(host, port);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
            // start reader thread
            new Thread(this::readerLoop).start();
            // send JOIN
            out.println("JOIN|" + name);
            return true;
        } catch (IOException e) {
            JOptionPane.showMessageDialog(frame, "Cannot connect: " + e.getMessage());
            return false;
        }
    }

    private void readerLoop() {
        String line;
        try {
            while ((line = in.readLine()) != null) {
                handleServerLine(line);
            }
        } catch (IOException e) {
            appendInfo("Connection lost.");
        }
    }

    private void handleServerLine(String raw) {
        // parse server messages
        String[] parts = raw.split("\\|", 4);
        String cmd = parts[0];
        if ("USERLIST".equals(cmd)) {
            SwingUtilities.invokeLater(() -> {
                userListModel.clear();
                if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                    String[] users = parts[1].split(",");
                    for (String u : users) userListModel.addElement(u);
                }
            });
        } else if ("MSG".equals(cmd)) {
            // MSG|from|to|text
            if (parts.length >= 4) {
                String from = parts[1];
                String to = parts[2];
                String text = parts[3].replace("\\n", "\n");
                String line = String.format("[%s -> %s] %s", from, to, text);
                appendMessage(line);
            }
        } else if ("INFO".equals(cmd)) {
            String msg = (parts.length >= 2) ? parts[1] : raw;
            appendInfo(msg);
        } else {
            appendInfo("RAW: " + raw);
        }
    }

    private void appendMessage(String s) {
        SwingUtilities.invokeLater(() -> {
            chatArea.append(s + "\n");
            chatArea.setCaretPosition(chatArea.getDocument().getLength());
        });
    }
    private void appendInfo(String s) {
        appendMessage("[info] " + s);
    }

    private void sendMessage() {
        if (out == null) return;
        String text = msgField.getText().trim();
        if (text.isEmpty()) return;

        String target = "ALL";
        String sel = userList.getSelectedValue();
        if (sel != null && !sel.equals(username)) {
            target = sel;
            sendRaw("MSG|" + target + "|" + text);
        } else {
            sendRaw("MSG|ALL|" + text);
        }
        msgField.setText("");
    }


    private void sendRaw(String s) {
        try { out.println(s); } catch (Exception e) { appendInfo("Send failed"); }
    }

    public static void main(String[] args) {
        String host = "localhost"; int port = 9090;
        if (args.length >= 1) host = args[0];
        if (args.length >= 2) {
            try { port = Integer.parseInt(args[1]); } catch(Exception ignore) {}
        }
        new ChatClientGUI(host, port);
    }
}
