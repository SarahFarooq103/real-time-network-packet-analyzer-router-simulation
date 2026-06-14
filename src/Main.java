import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

class Router {

    String id;
    int x, y;

    Map<String, Link> links = new HashMap<>();

    Queue<Packet> buffer = new LinkedList<>();

    int bufferSize = 5;

    AtomicInteger dropCount = new AtomicInteger(0);

    Router(String id, int x, int y) {

        this.id = id;
        this.x = x;
        this.y = y;
    }

    void addLink(Router neighbor, int latency) {

        Link link = new Link(this, neighbor, latency);

        links.put(neighbor.id, link);

        neighbor.links.put(
                this.id,
                new Link(neighbor, this, latency)
        );
    }
}

class Link {

    Router a, b;

    int latency;

    boolean active = true;

    Link(Router a, Router b, int latency) {

        this.a = a;
        this.b = b;
        this.latency = latency;
    }

    Router getOther(Router from) {

        return from == a ? b : a;
    }
}

class Packet {

    String id;

    String srcIp, dstIp;

    String protocol;

    int size;

    Packet(
            String id,
            String srcIp,
            String dstIp,
            String protocol,
            int size
    ) {

        this.id = id;
        this.srcIp = srcIp;
        this.dstIp = dstIp;
        this.protocol = protocol;
        this.size = size;
    }
}

class NetworkSimulator {

    Map<String, Router> routers = new HashMap<>();

    ScheduledExecutorService scheduler =
            Executors.newScheduledThreadPool(2);

    public void addRouter(String id, int x, int y) {

        routers.put(id, new Router(id, x, y));
    }

    public void addLink(
            String id1,
            String id2,
            int latency
    ) {

        Router r1 = routers.get(id1);

        Router r2 = routers.get(id2);

        if (r1 != null && r2 != null) {

            r1.addLink(r2, latency);
        }
    }

    public List<Router> shortestPath(
            Router src,
            Router dst
    ) {

        Map<Router, Integer> dist = new HashMap<>();

        Map<Router, Router> prev = new HashMap<>();

        PriorityQueue<Router> pq =
                new PriorityQueue<>(
                        Comparator.comparingInt(dist::get)
                );

        for (Router r : routers.values()) {

            dist.put(r, Integer.MAX_VALUE);
        }

        dist.put(src, 0);

        pq.add(src);

        while (!pq.isEmpty()) {

            Router u = pq.poll();

            if (u == dst) break;

            for (Link link : u.links.values()) {

                if (!link.active) continue;

                Router v = link.getOther(u);

                int newDist =
                        dist.get(u) + link.latency;

                if (newDist < dist.get(v)) {

                    dist.put(v, newDist);

                    prev.put(v, u);

                    pq.add(v);
                }
            }
        }

        List<Router> path = new ArrayList<>();

        for (
                Router at = dst;
                at != null;
                at = prev.get(at)
        ) {

            path.add(0, at);
        }

        return path;
    }

    public void transmitPacket(
            String srcId,
            String dstId,
            String protocol,
            int size,
            JTextArea logArea
    ) {

        Router src = routers.get(srcId);

        Router dst = routers.get(dstId);

        if (src == null || dst == null) {

            log("Invalid Source/Destination", logArea);

            return;
        }

        List<Router> path =
                shortestPath(src, dst);

        Packet pkt =
                new Packet(
                        UUID.randomUUID().toString(),
                        srcId,
                        dstId,
                        protocol,
                        size
                );

        forwardPacket(pkt, path, logArea);
    }

    private void forwardPacket(
            Packet pkt,
            List<Router> path,
            JTextArea logArea
    ) {

        scheduler.submit(() -> {

            for (int i = 0; i < path.size() - 1; i++) {

                Router current = path.get(i);

                Router next = path.get(i + 1);

                Link link = current.links.get(next.id);

                if (current.buffer.size() >= current.bufferSize) {

                    current.dropCount.incrementAndGet();

                    log(
                            "Packet dropped at "
                                    + current.id,
                            logArea
                    );

                    return;
                }

                current.buffer.add(pkt);

                try {

                    Thread.sleep(link.latency * 300L);

                } catch (InterruptedException e) {

                    e.printStackTrace();
                }

                current.buffer.remove(pkt);

                log(
                        "Packet moved "
                                + current.id
                                + " -> "
                                + next.id
                                + " | Protocol: "
                                + pkt.protocol,
                        logArea
                );
            }

            log(
                    "Packet reached "
                            + path.get(path.size() - 1).id,
                    logArea
            );
        });
    }

    private void log(
            String msg,
            JTextArea logArea
    ) {

        SwingUtilities.invokeLater(() -> {

            logArea.append(msg + "\n");
        });
    }

    public void buildDefaultTopology() {

        addRouter("A", 100, 200);

        addRouter("B", 300, 100);

        addRouter("C", 300, 300);

        addRouter("D", 500, 200);

        addLink("A", "B", 5);

        addLink("A", "C", 8);

        addLink("B", "D", 3);

        addLink("C", "D", 4);
    }
}

public class Main extends JFrame {

    private NetworkSimulator simulator;

    private JPanel canvas;

    private JTextArea logArea;

    private JTextArea summaryArea;

    private JComboBox<String> srcBox, dstBox;

    private JComboBox<String> protocolBox;

    private JTextField sizeField;

    private JTextField userInputField;

    private Router selectedRouter = null;

    private Point dragStart = null;

    private String selectedSource = "";

    private String selectedDestination = "";

    public Main() {

        setTitle("Network Simulator");

        setDefaultCloseOperation(EXIT_ON_CLOSE);

        setSize(1200, 800);

        setLayout(new BorderLayout());

        simulator = new NetworkSimulator();

        simulator.buildDefaultTopology();

        canvas = new JPanel() {

            @Override
            protected void paintComponent(Graphics g) {

                super.paintComponent(g);

                Graphics2D g2 = (Graphics2D) g;

                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                for (Router r : simulator.routers.values()) {

                    for (Link link : r.links.values()) {

                        Router other = link.getOther(r);

                        if (r.id.compareTo(other.id) > 0)
                            continue;

                        g2.setColor(
                                link.active
                                        ? new Color(0, 180, 0)
                                        : Color.GRAY
                        );

                        g2.setStroke(new BasicStroke(3));

                        g2.drawLine(
                                r.x,
                                r.y,
                                other.x,
                                other.y
                        );

                        g2.setColor(Color.BLACK);

                        g2.drawString(
                                link.latency + "ms",
                                (r.x + other.x) / 2,
                                (r.y + other.y) / 2
                        );
                    }
                }

                for (Router r : simulator.routers.values()) {

                    if (r.id.equals(selectedSource)) {

                        g2.setColor(new Color(0, 200, 0));

                    } else if (
                            r.id.equals(selectedDestination)
                    ) {

                        g2.setColor(new Color(220, 0, 0));

                    } else {

                        g2.setColor(new Color(0, 120, 255));
                    }

                    g2.fillOval(
                            r.x - 20,
                            r.y - 20,
                            40,
                            40
                    );

                    g2.setColor(Color.WHITE);

                    g2.drawString(
                            r.id,
                            r.x - 5,
                            r.y + 5
                    );
                }
            }
        };

        canvas.setBackground(Color.WHITE);

        canvas.addMouseListener(new MouseAdapter() {

            public void mousePressed(MouseEvent e) {

                dragStart = e.getPoint();

                selectedRouter =
                        findRouterAt(
                                e.getX(),
                                e.getY()
                        );
            }

            public void mouseReleased(MouseEvent e) {

                selectedRouter = null;

                dragStart = null;
            }
        });

        canvas.addMouseMotionListener(
                new MouseAdapter() {

                    public void mouseDragged(MouseEvent e) {

                        if (selectedRouter != null) {

                            selectedRouter.x = e.getX();

                            selectedRouter.y = e.getY();

                            canvas.repaint();
                        }
                    }
                });

        add(canvas, BorderLayout.CENTER);

        JPanel controlPanel =
                new JPanel(new GridBagLayout());

        controlPanel.setBackground(
                new Color(240, 240, 240)
        );

        controlPanel.setBorder(
                BorderFactory.createTitledBorder("Controls")
        );

        GridBagConstraints gbc =
                new GridBagConstraints();

        gbc.insets = new Insets(6, 6, 6, 6);

        gbc.gridx = 0;
        gbc.gridy = 0;

        controlPanel.add(
                new JLabel("User Input:"),
                gbc
        );

        userInputField =
                new JTextField(10);

        gbc.gridx = 1;

        controlPanel.add(userInputField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;

        controlPanel.add(new JLabel("Source:"), gbc);

        srcBox = new JComboBox<>(
                simulator.routers
                        .keySet()
                        .toArray(new String[0])
        );

        gbc.gridx = 1;

        controlPanel.add(srcBox, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;

        controlPanel.add(
                new JLabel("Destination:"),
                gbc
        );

        dstBox = new JComboBox<>(
                simulator.routers
                        .keySet()
                        .toArray(new String[0])
        );

        gbc.gridx = 1;

        controlPanel.add(dstBox, gbc);

        srcBox.addActionListener(e -> {

            selectedSource =
                    (String) srcBox.getSelectedItem();

            canvas.repaint();
        });

        dstBox.addActionListener(e -> {

            selectedDestination =
                    (String) dstBox.getSelectedItem();

            canvas.repaint();
        });

        gbc.gridx = 0;
        gbc.gridy = 3;

        controlPanel.add(
                new JLabel("Protocol:"),
                gbc
        );

        String[] protocols = {
                "TCP",
                "UDP",
                "HTTP",
                "HTTPS",
                "FTP",
                "DNS",
                "ICMP"
        };

        protocolBox =
                new JComboBox<>(protocols);

        gbc.gridx = 1;

        controlPanel.add(protocolBox, gbc);

        gbc.gridx = 0;
        gbc.gridy = 4;

        controlPanel.add(
                new JLabel("Packet Size:"),
                gbc
        );

        sizeField =
                new JTextField("512", 10);

        gbc.gridx = 1;

        controlPanel.add(sizeField, gbc);

        JButton sendBtn =
                new JButton("Transmit Packet");

        sendBtn.setBackground(
                new Color(0, 140, 255)
        );

        sendBtn.setForeground(Color.WHITE);

        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.gridwidth = 2;

        controlPanel.add(sendBtn, gbc);

        sendBtn.addActionListener(e -> {

            String src =
                    (String) srcBox.getSelectedItem();

            String dst =
                    (String) dstBox.getSelectedItem();

            String protocol =
                    (String) protocolBox.getSelectedItem();

            int size =
                    Integer.parseInt(sizeField.getText());

            simulator.transmitPacket(
                    src,
                    dst,
                    protocol,
                    size,
                    logArea
            );
        });

        JButton summaryBtn =
                new JButton("Show Summary");

        summaryBtn.setBackground(
                new Color(0, 180, 120)
        );

        summaryBtn.setForeground(Color.WHITE);

        gbc.gridy = 6;

        controlPanel.add(summaryBtn, gbc);

        summaryBtn.addActionListener(e -> {

            String summary =
                    "===== SUMMARY =====\n\n"
                            + "User Input: "
                            + userInputField.getText()
                            + "\n\n"
                            + "Source: "
                            + srcBox.getSelectedItem()
                            + "\n"
                            + "Destination: "
                            + dstBox.getSelectedItem()
                            + "\n"
                            + "Protocol: "
                            + protocolBox.getSelectedItem()
                            + "\n"
                            + "Packet Size: "
                            + sizeField.getText()
                            + "\n";

            summaryArea.setText(summary);
        });

        JButton resetBtn =
                new JButton("Reset");

        resetBtn.setBackground(
                new Color(220, 50, 50)
        );

        resetBtn.setForeground(Color.WHITE);

        gbc.gridy = 7;

        controlPanel.add(resetBtn, gbc);

        resetBtn.addActionListener(e -> {

            userInputField.setText("");

            sizeField.setText("512");

            protocolBox.setSelectedIndex(0);

            logArea.setText("");

            summaryArea.setText("");

            selectedSource = "";

            selectedDestination = "";

            srcBox.setSelectedIndex(0);

            dstBox.setSelectedIndex(0);

            canvas.repaint();
        });

        add(controlPanel, BorderLayout.EAST);

        summaryArea =
                new JTextArea(8, 30);

        summaryArea.setEditable(false);

        summaryArea.setFont(
                new Font("Arial", Font.BOLD, 14)
        );

        JScrollPane summaryScroll =
                new JScrollPane(summaryArea);

        summaryScroll.setBorder(
                BorderFactory.createTitledBorder("Summary")
        );

        add(summaryScroll, BorderLayout.NORTH);

        logArea =
                new JTextArea(10, 40);

        logArea.setEditable(false);

        JScrollPane scrollLog =
                new JScrollPane(logArea);

        scrollLog.setBorder(
                BorderFactory.createTitledBorder("Packet Log")
        );

        add(scrollLog, BorderLayout.SOUTH);

        new javax.swing.Timer(
                500,
                e -> canvas.repaint()
        ).start();
    }

    private Router findRouterAt(int x, int y) {

        for (Router r : simulator.routers.values()) {

            if (Math.hypot(x - r.x, y - r.y) < 25) {

                return r;
            }
        }

        return null;
    }

    public static void main(String[] args) {

        SwingUtilities.invokeLater(() -> {

            new Main().setVisible(true);
        });
    }
}