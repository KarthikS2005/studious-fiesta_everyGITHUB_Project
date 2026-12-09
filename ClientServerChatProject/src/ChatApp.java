
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ChatApp {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            String[] choices = {"Start Server", "Open Client"};
            int choice = JOptionPane.showOptionDialog(null,
                    "Multi-Protocol Client–Server Chat\nChoose which window to open:",
                    "Computer Networks Project", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.INFORMATION_MESSAGE, null, choices, choices[0]);
            if (choice == 0) new ServerWindow();
            else if (choice == 1) new ClientWindow();
        });
    }
}

class ServerWindow extends JFrame {
    private final JTextArea log = new JTextArea();
    private final DefaultListModel<String> usersModel = new DefaultListModel<>();
    private final JLabel status = new JLabel("● Server stopped");
    private ChatServer server;

    ServerWindow() {
        super("Chat Server | Computer Networks");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(760, 520);
        setLocationByPlatform(true);

        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JList<String> users = new JList<>(usersModel);
        users.setBorder(new EmptyBorder(8, 8, 8, 8));

        JButton start = new JButton("Start Server");
        JButton stop = new JButton("Stop Server");
        stop.setEnabled(false);
        start.addActionListener(e -> {
            if (server == null || !server.running) {
                server = new ChatServer(this);
                server.start();
                start.setEnabled(false);
                stop.setEnabled(true);
                status.setText("● Server running | TCP 5000 | UDP 5001");
                status.setForeground(new Color(20, 130, 70));
            }
        });
        stop.addActionListener(e -> {
            if (server != null) server.stopServer();
            start.setEnabled(true);
            stop.setEnabled(false);
            status.setText("● Server stopped");
            status.setForeground(Color.RED);
        });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        top.add(start);
        top.add(stop);
        top.add(status);

        JPanel right = new JPanel(new BorderLayout());
        right.add(new JLabel("  CONNECTED CLIENTS", JLabel.LEFT), BorderLayout.NORTH);
        right.add(new JScrollPane(users), BorderLayout.CENTER);
        right.setPreferredSize(new Dimension(190, 100));

        add(top, BorderLayout.NORTH);
        add(new JScrollPane(log), BorderLayout.CENTER);
        add(right, BorderLayout.EAST);
        add(new JLabel("  TCP: 5000    UDP: 5001    |    Keep this window running while clients connect."),
                BorderLayout.SOUTH);
        setVisible(true);
        append("Welcome. Click Start Server to begin listening for clients.");
    }

    void append(String s) {
        SwingUtilities.invokeLater(() -> {
            log.append(s + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        });
    }

    void setUsers(Iterable<String> names) {
        SwingUtilities.invokeLater(() -> {
            usersModel.clear();
            for (String n : names) usersModel.addElement(n);
        });
    }
}

class ChatServer {
    private final ServerWindow ui;
    volatile boolean running = false;
    private ServerSocket tcpServer;
    private DatagramSocket udpServer;
    private final Map<String, TcpPeer> tcpPeers = new ConcurrentHashMap<>();
    private final Map<String, InetSocketAddress> udpPeers = new ConcurrentHashMap<>();

    ChatServer(ServerWindow ui) { this.ui = ui; }

    void start() {
        running = true;
        new Thread(this::runTcp, "TCP-Acceptor").start();
        new Thread(this::runUdp, "UDP-Receiver").start();
        ui.append("Server started. Waiting for TCP and UDP clients...");
    }

    private void runTcp() {
        try {
            tcpServer = new ServerSocket(5000);
            while (running) {
                Socket socket = tcpServer.accept();
                new Thread(() -> handleTcp(socket), "TCP-Client-" + socket.getPort()).start();
            }
        } catch (IOException e) {
            if (running) ui.append("TCP server error: " + e.getMessage());
        }
    }

    private void handleTcp(Socket socket) {
        String name = null;
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
            String line;
            while (running && (line = in.readLine()) != null) {
                String[] p = line.split("\\t", 3);
                if (p[0].equals("JOIN") && p.length >= 2) {
                    name = cleanName(p[1]);
                    tcpPeers.put(name, new TcpPeer(name, out));
                    ui.append("[TCP] " + name + " connected from " + socket.getInetAddress().getHostAddress());
                    updateUsers();
                    sendTcp(out, "SYSTEM\tConnected to server using TCP.");
                } else if (p[0].equals("MSG") && p.length == 3 && name != null) {
                    sendTcpPrivate(name, p[1], p[2]);
                } else if (p[0].equals("BROADCAST") && p.length >= 2 && name != null) {
                    broadcastTcp(name, p.length == 2 ? p[1] : p[1] + "\t" + p[2]);
                } else if (p[0].equals("QUIT")) break;
            }
        } catch (IOException e) {
            if (running) ui.append("[TCP] Client connection ended: " + e.getMessage());
        } finally {
            if (name != null) {
                tcpPeers.remove(name);
                ui.append("[TCP] " + name + " disconnected.");
                updateUsers();
            }
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private void runUdp() {
        try {
            udpServer = new DatagramSocket(5001);
            byte[] buffer = new byte[4096];
            while (running) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                udpServer.receive(packet);
                String msg = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
                String[] p = msg.split("\\t", 3);
                InetSocketAddress address = new InetSocketAddress(packet.getAddress(), packet.getPort());
                if (p[0].equals("JOIN") && p.length >= 2) {
                    String name = cleanName(p[1]);
                    udpPeers.put(name, address);
                    ui.append("[UDP] " + name + " registered from " + packet.getAddress().getHostAddress());
                    updateUsers();
                    sendUdp(address, "SYSTEM\tConnected to server using UDP.");
                } else if (p[0].equals("MSG") && p.length == 3) {
                    sendUdpPrivate(findUdpName(address), p[1], p[2]);
                } else if (p[0].equals("BROADCAST") && p.length >= 2) {
                    broadcastUdp(findUdpName(address), p.length == 2 ? p[1] : p[1] + "\t" + p[2]);
                } else if (p[0].equals("QUIT") && p.length >= 2) {
                    udpPeers.remove(p[1]);
                    ui.append("[UDP] " + p[1] + " disconnected.");
                    updateUsers();
                }
            }
        } catch (SocketException e) {
            if (running) ui.append("UDP server error: " + e.getMessage());
        } catch (IOException e) {
            if (running) ui.append("UDP receive error: " + e.getMessage());
        }
    }

    private String findUdpName(InetSocketAddress a) {
        for (Map.Entry<String, InetSocketAddress> e : udpPeers.entrySet())
            if (e.getValue().equals(a)) return e.getKey();
        return "UDP-Client";
    }

    private void sendTcpPrivate(String from, String to, String text) {
        TcpPeer peer = tcpPeers.get(to);
        if (peer == null) {
            TcpPeer sender = tcpPeers.get(from);
            if (sender != null) sendTcp(sender.out, "SYSTEM\tUser '" + to + "' is not connected using TCP.");
            return;
        }
        sendTcp(peer.out, "FROM\t" + from + "\t[Private] " + text);
        ui.append("[TCP PRIVATE] " + from + " -> " + to + ": " + text);
    }

    private void broadcastTcp(String from, String text) {
        for (TcpPeer p : tcpPeers.values()) sendTcp(p.out, "FROM\t" + from + "\t[Broadcast] " + text);
        ui.append("[TCP BROADCAST] " + from + ": " + text);
    }

    private void sendUdpPrivate(String from, String to, String text) {
        InetSocketAddress peer = udpPeers.get(to);
        if (peer == null) {
            InetSocketAddress sender = udpPeers.get(from);
            if (sender != null) sendUdp(sender, "SYSTEM\tUser '" + to + "' is not connected using UDP.");
            return;
        }
        sendUdp(peer, "FROM\t" + from + "\t[Private] " + text);
        ui.append("[UDP PRIVATE] " + from + " -> " + to + ": " + text);
    }

    private void broadcastUdp(String from, String text) {
        for (InetSocketAddress a : udpPeers.values()) sendUdp(a, "FROM\t" + from + "\t[Broadcast] " + text);
        ui.append("[UDP BROADCAST] " + from + ": " + text);
    }

    private void sendUdp(InetSocketAddress address, String message) {
        try {
            byte[] data = message.getBytes(StandardCharsets.UTF_8);
            udpServer.send(new DatagramPacket(data, data.length, address));
        } catch (IOException e) { ui.append("UDP send error: " + e.getMessage()); }
    }

    private void sendTcp(PrintWriter out, String message) { out.println(message); }

    private String cleanName(String n) {
        String result = n.replaceAll("[\\t\\r\\n]", "").trim();
        return result.isEmpty() ? "Guest" : result;
    }

    private void updateUsers() {
        java.util.List<String> all = new java.util.ArrayList<>();
        tcpPeers.keySet().forEach(n -> all.add(n + " (TCP)"));
        udpPeers.keySet().forEach(n -> all.add(n + " (UDP)"));
        ui.setUsers(all);
    }

    void stopServer() {
        running = false;
        try { if (tcpServer != null) tcpServer.close(); } catch (IOException ignored) {}
        if (udpServer != null) udpServer.close();
        for (TcpPeer p : tcpPeers.values()) try { p.out.close(); } catch (Exception ignored) {}
        tcpPeers.clear();
        udpPeers.clear();
        updateUsers();
        ui.append("Server stopped.");
    }

    static class TcpPeer {
        final String name; final PrintWriter out;
        TcpPeer(String name, PrintWriter out) { this.name = name; this.out = out; }
    }
}

class ClientWindow extends JFrame {
    private final JTextArea chat = new JTextArea();
    private final JTextField host = new JTextField("127.0.0.1", 11);
    private final JTextField username = new JTextField("Student1", 9);
    private final JComboBox<String> protocol = new JComboBox<>(new String[]{"TCP", "UDP"});
    private final JTextField recipient = new JTextField("ALL", 9);
    private final JTextField message = new JTextField();
    private final JLabel state = new JLabel("● Disconnected");
    private Socket tcpSocket;
    private BufferedReader tcpIn;
    private PrintWriter tcpOut;
    private DatagramSocket udpSocket;
    private InetAddress serverAddress;
    private boolean connected = false;

    ClientWindow() {
        super("Chat Client | Computer Networks");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(760, 540);
        setLocationByPlatform(true);

        chat.setEditable(false);
        chat.setFont(new Font("SansSerif", Font.PLAIN, 14));
        chat.setLineWrap(true);
        chat.setWrapStyleWord(true);

        JButton connect = new JButton("Connect");
        JButton disconnect = new JButton("Disconnect");
        JButton send = new JButton("Send Private");
        JButton broadcast = new JButton("Broadcast");
        disconnect.setEnabled(false);
        send.setEnabled(false);
        broadcast.setEnabled(false);

        JPanel connection = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 8));
        connection.add(new JLabel("Server IP:")); connection.add(host);
        connection.add(new JLabel("Name:")); connection.add(username);
        connection.add(new JLabel("Protocol:")); connection.add(protocol);
        connection.add(connect); connection.add(disconnect);

        JPanel compose = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 8));
        compose.add(new JLabel("To:")); compose.add(recipient);
        compose.add(message);
        message.setPreferredSize(new Dimension(240, 30));
        compose.add(send); compose.add(broadcast);

        connect.addActionListener(e -> {
            try {
                connectToServer();
                connect.setEnabled(false); disconnect.setEnabled(true);
                send.setEnabled(true); broadcast.setEnabled(true);
                host.setEnabled(false); username.setEnabled(false); protocol.setEnabled(false);
            } catch (Exception ex) {
                append("Connection failed: " + ex.getMessage());
                closeConnection();
            }
        });
        disconnect.addActionListener(e -> {
            closeConnection();
            connect.setEnabled(true); disconnect.setEnabled(false);
            send.setEnabled(false); broadcast.setEnabled(false);
            host.setEnabled(true); username.setEnabled(true); protocol.setEnabled(true);
        });
        send.addActionListener(e -> sendPrivate());
        broadcast.addActionListener(e -> sendBroadcast());
        message.addActionListener(e -> sendBroadcast());

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(compose, BorderLayout.CENTER);
        bottom.add(state, BorderLayout.SOUTH);

        add(connection, BorderLayout.NORTH);
        add(new JScrollPane(chat), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        setVisible(true);
        append("Enter a server IP, choose TCP or UDP, and click Connect.");
        append("Use recipient ALL for broadcast, or enter a connected username for private chat.");
    }

    private void connectToServer() throws Exception {
        serverAddress = InetAddress.getByName(host.getText().trim());
        String name = username.getText().trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Enter a username.");
        String mode = (String) protocol.getSelectedItem();
        if ("TCP".equals(mode)) {
            tcpSocket = new Socket();
            tcpSocket.connect(new InetSocketAddress(serverAddress, 5000), 4000);
            tcpIn = new BufferedReader(new InputStreamReader(tcpSocket.getInputStream(), StandardCharsets.UTF_8));
            tcpOut = new PrintWriter(new OutputStreamWriter(tcpSocket.getOutputStream(), StandardCharsets.UTF_8), true);
            tcpOut.println("JOIN\t" + name);
            new Thread(this::readTcp, "TCP-Reader-" + name).start();
        } else {
            udpSocket = new DatagramSocket();
            udpSocket.setSoTimeout(0);
            sendUdp("JOIN\t" + name);
            new Thread(this::readUdp, "UDP-Reader-" + name).start();
        }
        connected = true;
        state.setText("● Connected using " + mode);
        state.setForeground(new Color(20, 130, 70));
        append("Connected to " + host.getText() + " using " + mode + ".");
    }

    private void readTcp() {
        try {
            String line;
            while (connected && (line = tcpIn.readLine()) != null) displayServerMessage(line);
        } catch (IOException e) {
            if (connected) append("TCP connection closed.");
        }
    }

    private void readUdp() {
        byte[] buffer = new byte[4096];
        while (connected && udpSocket != null && !udpSocket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                udpSocket.receive(packet);
                String line = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
                displayServerMessage(line);
            } catch (IOException e) {
                if (connected) append("UDP receive error: " + e.getMessage());
                break;
            }
        }
    }

    private void displayServerMessage(String line) {
        String[] p = line.split("\\t", 3);
        if (p[0].equals("FROM") && p.length == 3) append(p[1] + ": " + p[2]);
        else if (p[0].equals("SYSTEM") && p.length >= 2) append("[SERVER] " + p[1]);
        else append(line);
    }

    private void sendPrivate() {
        if (!connected) return;
        String to = recipient.getText().trim();
        String msg = message.getText().trim();
        if (msg.isEmpty()) return;
        if (to.isEmpty() || to.equalsIgnoreCase("ALL")) {
            append("Enter a specific username for private messaging.");
            return;
        }
        sendPayload("MSG\t" + to + "\t" + safeMessage(msg));
        append("[You -> " + to + "] " + msg);
        message.setText("");
    }

    private void sendBroadcast() {
        if (!connected) return;
        String msg = message.getText().trim();
        if (msg.isEmpty()) return;
        sendPayload("BROADCAST\t" + safeMessage(msg));
        append("[You -> Everyone] " + msg);
        message.setText("");
    }

    private String safeMessage(String s) { return s.replace('\t', ' ').replace('\n', ' '); }

    private void sendPayload(String payload) {
        if ("TCP".equals(protocol.getSelectedItem())) tcpOut.println(payload);
        else sendUdp(payload);
    }

    private void sendUdp(String payload) {
        try {
            byte[] data = payload.getBytes(StandardCharsets.UTF_8);
            udpSocket.send(new DatagramPacket(data, data.length, serverAddress, 5001));
        } catch (IOException e) { append("UDP send failed: " + e.getMessage()); }
    }

    private void closeConnection() {
        if (!connected) return;
        connected = false;
        String name = username.getText().trim();
        try {
            if ("TCP".equals(protocol.getSelectedItem())) {
                if (tcpOut != null) tcpOut.println("QUIT");
                if (tcpSocket != null) tcpSocket.close();
            } else {
                if (udpSocket != null && !udpSocket.isClosed()) sendUdp("QUIT\t" + name);
                if (udpSocket != null) udpSocket.close();
            }
        } catch (Exception ignored) {}
        state.setText("● Disconnected");
        state.setForeground(Color.RED);
        append("Disconnected.");
    }

    private void append(String s) {
        SwingUtilities.invokeLater(() -> {
            chat.append(s + "\n");
            chat.setCaretPosition(chat.getDocument().getLength());
        });
    }
}
