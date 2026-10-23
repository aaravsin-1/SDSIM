package submission.gui;

import javafx.animation.AnimationTimer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import submission.db.DatabaseManager;
import submission.db.ServerDAO;
import submission.db.ServerDAOImpl;
import submission.db.ServerEntity;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * GNS3-style Interactive Network & Server Topology Studio.
 * Renders a draggable, zoomable CAD-style topology canvas showing client traffic generators,
 * load balancer dispatchers, regional gateways, and server rack nodes with real-time links,
 * packet flow animations, and load bars.
 */
public class TopologyCanvasView extends BorderPane {

    private final Canvas canvas;
    private final List<TopologyNode> nodes = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final List<AnimatedPacket> packets = new ArrayList<>();

    private TopologyNode selectedNode = null;
    private TopologyNode draggedNode = null;
    private double dragOffsetX, dragOffsetY;

    // Node Inspector Controls
    private final Label inspectorTitle = new Label("NODE INSPECTOR");
    private final Label inspectorIdVal = new Label("-");
    private final Label inspectorNameVal = new Label("-");
    private final Label inspectorRegionVal = new Label("-");
    private final Label inspectorCoresVal = new Label("-");
    private final Label inspectorRamVal = new Label("-");
    private final ProgressBar inspectorLoadBar = new ProgressBar(0.0);
    private final Label inspectorStatusVal = new Label("-");

    // Simulation status
    private boolean isSimulating = false;
    private final Random random = new Random();
    private final ComboBox<String> algoSelector = new ComboBox<>();
    private final ServerDAO serverDao = new ServerDAOImpl(DatabaseManager.getInstance());

    public static class Link {
        public final TopologyNode source;
        public final TopologyNode target;
        public final String label;
        public double trafficLevel; // 0.0 to 1.0

        public Link(TopologyNode source, TopologyNode target, String label) {
            this.source = source;
            this.target = target;
            this.label = label;
            this.trafficLevel = 0.1;
        }
    }

    private static class AnimatedPacket {
        public final Link link;
        public double progress; // 0.0 to 1.0
        public final double speed;

        public AnimatedPacket(Link link, double speed) {
            this.link = link;
            this.progress = 0.0;
            this.speed = speed;
        }
    }

    public TopologyCanvasView() {
        // Center: Interactive Canvas inside a responsive Pane
        canvas = new Canvas(1100, 680);
        Pane canvasPane = new Pane(canvas);
        canvasPane.setStyle("-fx-background-color: #0e1117;");

        // Bind canvas resize
        canvas.widthProperty().bind(canvasPane.widthProperty());
        canvas.heightProperty().bind(canvasPane.heightProperty());
        canvas.widthProperty().addListener((obs, oldV, newV) -> render());
        canvas.heightProperty().addListener((obs, oldV, newV) -> render());

        setupMouseInteractions();
        setTop(createTopControlToolbar());
        setLeft(createLeftPalette());
        setCenter(canvasPane);
        setRight(createRightInspector());

        initDefaultTopology();

        // Start animation render loop (~60 FPS)
        AnimationTimer timer = new AnimationTimer() {
            private long lastSpawn = 0;

            @Override
            public void handle(long now) {
                if (isSimulating) {
                    // Periodically spawn packet pulses
                    if (now - lastSpawn > 180_000_000L) { // ~180ms
                        lastSpawn = now;
                        for (Link link : links) {
                            if (random.nextDouble() < 0.6) {
                                packets.add(new AnimatedPacket(link, 0.015 + random.nextDouble() * 0.025));
                            }
                        }
                    }

                    // Update nodes dynamic load
                    for (TopologyNode node : nodes) {
                        if (node.getType() == TopologyNode.NodeType.SERVER) {
                            double delta = (random.nextDouble() - 0.48) * 4.0;
                            double newLoad = Math.max(5.0, Math.min(96.0, node.getCurrentLoadPercent() + delta));
                            node.setCurrentLoadPercent(newLoad);
                        }
                    }
                }

                // Update packet positions
                packets.removeIf(p -> {
                    p.progress += p.speed;
                    return p.progress >= 1.0;
                });

                render();
            }
        };
        timer.start();
    }

    private HBox createTopControlToolbar() {
        HBox bar = new HBox(12);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("header-bar");

        Label title = new Label("GNS3 TOPOLOGY STUDIO");
        title.getStyleClass().add("title-label");

        algoSelector.getItems().addAll(
                "Peak EWMA P2C (SOTA)",
                "HPX Adaptive Work-Stealing (SOTA)",
                "Predictive Latency Gradient PLGO (SOTA)",
                "Least Connections",
                "Weighted Round Robin",
                "Round Robin"
        );
        algoSelector.setValue("Peak EWMA P2C (SOTA)");

        Button btnRun = new Button("Run Simulation");
        btnRun.getStyleClass().add("button-success");

        Button btnBurst = new Button("Inject Traffic (+500 req)");
        btnBurst.getStyleClass().add("button-primary");

        Button btnReset = new Button("Reset Topology");
        Button btnSyncDb = new Button("Save Nodes to DB");

        btnRun.setOnAction(e -> {
            isSimulating = !isSimulating;
            if (isSimulating) {
                btnRun.setText("Pause Simulation");
                btnRun.setStyle("-fx-background-color: #b45309; -fx-text-fill: white;");
                for (Link link : links) link.trafficLevel = 0.75;
            } else {
                btnRun.setText("Run Simulation");
                btnRun.setStyle("");
                btnRun.getStyleClass().add("button-success");
                for (Link link : links) link.trafficLevel = 0.1;
            }
        });

        btnBurst.setOnAction(e -> {
            for (Link link : links) {
                for (int i = 0; i < 3; i++) {
                    packets.add(new AnimatedPacket(link, 0.02 + (i * 0.01)));
                }
            }
            for (TopologyNode node : nodes) {
                if (node.getType() == TopologyNode.NodeType.SERVER) {
                    node.setCurrentLoadPercent(Math.min(98.0, node.getCurrentLoadPercent() + 15.0));
                }
            }
        });

        btnReset.setOnAction(e -> initDefaultTopology());

        btnSyncDb.setOnAction(e -> {
            try {
                for (TopologyNode n : nodes) {
                    if (n.getType() == TopologyNode.NodeType.SERVER) {
                        ServerEntity ent = new ServerEntity(n.getId(), n.getName(), n.getRegion(), 19.07, 72.87, n.getCores(), n.getRamGb(), n.getStatus());
                        if (serverDao.findById(n.getId()).isPresent()) {
                            serverDao.update(ent);
                        } else {
                            serverDao.insert(ent);
                        }
                    }
                }
                Alert alert = new Alert(Alert.AlertType.INFORMATION, "All topology server nodes synced to SQLite database (servers table).");
                alert.setHeaderText("Database Sync Complete");
                alert.showAndWait();
            } catch (SQLException ex) {
                Alert err = new Alert(Alert.AlertType.ERROR, "Database error: " + ex.getMessage());
                err.showAndWait();
            }
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        bar.getChildren().addAll(title, new Separator(), new Label("Algorithm:"), algoSelector, btnRun, btnBurst, btnReset, spacer, btnSyncDb);
        return bar;
    }

    private VBox createLeftPalette() {
        VBox palette = new VBox(10);
        palette.setPadding(new Insets(12));
        palette.setPrefWidth(180);
        palette.setStyle("-fx-background-color: #141822; -fx-border-color: #242a3a; -fx-border-width: 0 1 0 0;");

        Label header = new Label("NODE PALETTE");
        header.setStyle("-fx-font-weight: bold; -fx-text-fill: #94a3b8; -fx-font-size: 11px;");

        Button btnAddEntry = new Button("+ Entry Node (4c/8G)");
        btnAddEntry.setMaxWidth(Double.MAX_VALUE);
        btnAddEntry.setOnAction(e -> addServerNode("Entry-Tier", 4, 8.0));

        Button btnAddMid = new Button("+ Mid Node (8c/16G)");
        btnAddMid.setMaxWidth(Double.MAX_VALUE);
        btnAddMid.setOnAction(e -> addServerNode("Mid-Tier", 8, 16.0));

        Button btnAddHigh = new Button("+ HiPerf Node (32c/64G)");
        btnAddHigh.setMaxWidth(Double.MAX_VALUE);
        btnAddHigh.setOnAction(e -> addServerNode("HiPerf-Tier", 32, 64.0));

        Button btnAddGraviton = new Button("+ Graviton (64c/128G)");
        btnAddGraviton.setMaxWidth(Double.MAX_VALUE);
        btnAddGraviton.setOnAction(e -> addServerNode("Graviton-c7g", 64, 128.0));

        Button btnPresetAws = new Button("Load AWS Fleet Preset");
        btnPresetAws.setMaxWidth(Double.MAX_VALUE);
        btnPresetAws.getStyleClass().add("button-primary");
        btnPresetAws.setOnAction(e -> initAwsFleetTopology());

        palette.getChildren().addAll(header, new Separator(), btnAddEntry, btnAddMid, btnAddHigh, btnAddGraviton, new Separator(), btnPresetAws);
        return palette;
    }

    private VBox createRightInspector() {
        VBox inspector = new VBox(12);
        inspector.setPadding(new Insets(14));
        inspector.setPrefWidth(220);
        inspector.setStyle("-fx-background-color: #141822; -fx-border-color: #242a3a; -fx-border-width: 0 0 0 1;");

        inspectorTitle.getStyleClass().add("title-label");
        inspectorTitle.setStyle("-fx-font-size: 13px;");

        VBox propList = new VBox(8);
        propList.getChildren().addAll(
                makePropertyRow("Node ID:", inspectorIdVal),
                makePropertyRow("Name:", inspectorNameVal),
                makePropertyRow("Region:", inspectorRegionVal),
                makePropertyRow("Cores:", inspectorCoresVal),
                makePropertyRow("RAM:", inspectorRamVal),
                makePropertyRow("Status:", inspectorStatusVal)
        );

        Label loadLabel = new Label("Real-time CPU Utilization:");
        loadLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #94a3b8;");
        inspectorLoadBar.setMaxWidth(Double.MAX_VALUE);

        inspector.getChildren().addAll(inspectorTitle, new Separator(), propList, new Separator(), loadLabel, inspectorLoadBar);
        return inspector;
    }

    private HBox makePropertyRow(String labelText, Label valLabel) {
        HBox row = new HBox(6);
        Label lbl = new Label(labelText);
        lbl.setStyle("-fx-font-size: 11px; -fx-text-fill: #64748b; -fx-font-weight: bold;");
        valLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #e2e8f0;");
        row.getChildren().addAll(lbl, valLabel);
        return row;
    }

    private void updateInspector(TopologyNode node) {
        if (node == null) {
            inspectorIdVal.setText("-");
            inspectorNameVal.setText("-");
            inspectorRegionVal.setText("-");
            inspectorCoresVal.setText("-");
            inspectorRamVal.setText("-");
            inspectorStatusVal.setText("-");
            inspectorLoadBar.setProgress(0.0);
            return;
        }
        inspectorIdVal.setText(node.getId());
        inspectorNameVal.setText(node.getName());
        inspectorRegionVal.setText(node.getRegion());
        inspectorCoresVal.setText(node.getCores() + " vCPU");
        inspectorRamVal.setText(node.getRamGb() + " GB");
        inspectorStatusVal.setText(node.getStatus());
        inspectorLoadBar.setProgress(node.getCurrentLoadPercent() / 100.0);
    }

    private void addServerNode(String namePrefix, int cores, double ramGb) {
        int idx = nodes.size() + 1;
        String id = "node-" + idx;
        double x = 450 + (random.nextDouble() * 250);
        double y = 150 + (random.nextDouble() * 300);
        TopologyNode node = new TopologyNode(id, namePrefix + "-" + idx, TopologyNode.NodeType.SERVER, x, y, "MUMBAI", cores, ramGb);
        node.setCurrentLoadPercent(20.0 + random.nextDouble() * 30.0);
        nodes.add(node);

        // Find Load Balancer node and link it
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                links.add(new Link(n, node, "1.2ms / 10Gbps"));
                break;
            }
        }
        render();
    }

    private void initDefaultTopology() {
        nodes.clear();
        links.clear();
        packets.clear();

        // 1. Client Traffic Generator (Left)
        TopologyNode client = new TopologyNode("client-gen", "Global Traffic Generator", TopologyNode.NodeType.CLIENT, 80, 320, "WAN", 0, 0);

        // 2. Central Load Balancer Router
        TopologyNode lb = new TopologyNode("jplb-core", "JPLB Enterprise Dispatcher", TopologyNode.NodeType.LOAD_BALANCER, 280, 320, "ap-south-1", 16, 64);

        // Link client to LB
        links.add(new Link(client, lb, "WAN / 40Gbps"));

        // 3. Server Fleet Nodes
        TopologyNode s1 = new TopologyNode("srv-mum-01", "Edge-Mumbai-01", TopologyNode.NodeType.SERVER, 550, 140, "MUMBAI", 8, 32);
        TopologyNode s2 = new TopologyNode("srv-mum-02", "Core-Mumbai-02", TopologyNode.NodeType.SERVER, 550, 260, "MUMBAI", 32, 128);
        TopologyNode s3 = new TopologyNode("srv-fra-01", "EU-Frankfurt-01", TopologyNode.NodeType.SERVER, 550, 380, "FRANKFURT", 16, 64);
        TopologyNode s4 = new TopologyNode("srv-sin-01", "APAC-Singapore-01", TopologyNode.NodeType.SERVER, 550, 500, "SINGAPORE", 16, 64);

        s1.setCurrentLoadPercent(35.0);
        s2.setCurrentLoadPercent(42.0);
        s3.setCurrentLoadPercent(28.0);
        s4.setCurrentLoadPercent(50.0);

        nodes.add(client);
        nodes.add(lb);
        nodes.add(s1);
        nodes.add(s2);
        nodes.add(s3);
        nodes.add(s4);

        links.add(new Link(lb, s1, "0.5ms / 10Gbps"));
        links.add(new Link(lb, s2, "0.5ms / 40Gbps"));
        links.add(new Link(lb, s3, "115ms / 10Gbps"));
        links.add(new Link(lb, s4, "42ms / 10Gbps"));

        selectedNode = s2;
        updateInspector(selectedNode);
        render();
    }

    private void initAwsFleetTopology() {
        nodes.clear();
        links.clear();
        packets.clear();

        TopologyNode client = new TopologyNode("client-gen", "Global WAN Traffic", TopologyNode.NodeType.CLIENT, 80, 320, "WAN", 0, 0);
        TopologyNode lb = new TopologyNode("jplb-aws", "AWS NLB HyperScale", TopologyNode.NodeType.LOAD_BALANCER, 280, 320, "Global", 32, 128);
        links.add(new Link(client, lb, "DirectConnect 100G"));

        // Regions
        TopologyNode r1 = new TopologyNode("r-mumbai", "ap-south-1 (Mumbai)", TopologyNode.NodeType.CLOUD_REGION, 520, 180, "MUMBAI", 64, 256);
        TopologyNode r2 = new TopologyNode("r-frankfurt", "eu-central-1 (Frankfurt)", TopologyNode.NodeType.CLOUD_REGION, 520, 320, "FRANKFURT", 64, 256);
        TopologyNode r3 = new TopologyNode("r-oregon", "us-west-2 (Oregon)", TopologyNode.NodeType.CLOUD_REGION, 520, 460, "US_WEST", 64, 256);

        links.add(new Link(lb, r1, "2ms fiber"));
        links.add(new Link(lb, r2, "110ms fiber"));
        links.add(new Link(lb, r3, "185ms transpacific"));

        // Compute instances behind regions
        TopologyNode s1 = new TopologyNode("i-c6i-4xl", "c6i.4xlarge [Mumbai]", TopologyNode.NodeType.SERVER, 780, 140, "MUMBAI", 16, 32);
        TopologyNode s2 = new TopologyNode("i-c7g-8xl", "c7g.8xlarge [Mumbai]", TopologyNode.NodeType.SERVER, 780, 220, "MUMBAI", 32, 64);
        TopologyNode s3 = new TopologyNode("i-m6i-4xl", "m6i.4xlarge [Frankfurt]", TopologyNode.NodeType.SERVER, 780, 320, "FRANKFURT", 16, 64);
        TopologyNode s4 = new TopologyNode("i-r6i-8xl", "r6i.8xlarge [Oregon]", TopologyNode.NodeType.SERVER, 780, 460, "US_WEST", 32, 256);

        links.add(new Link(r1, s1, "0.1ms VPC"));
        links.add(new Link(r1, s2, "0.1ms VPC"));
        links.add(new Link(r2, s3, "0.1ms VPC"));
        links.add(new Link(r3, s4, "0.1ms VPC"));

        nodes.add(client);
        nodes.add(lb);
        nodes.add(r1);
        nodes.add(r2);
        nodes.add(r3);
        nodes.add(s1);
        nodes.add(s2);
        nodes.add(s3);
        nodes.add(s4);

        render();
    }

    private void setupMouseInteractions() {
        canvas.setOnMousePressed(e -> {
            draggedNode = null;
            for (int i = nodes.size() - 1; i >= 0; i--) {
                TopologyNode n = nodes.get(i);
                if (n.contains(e.getX(), e.getY(), 40)) {
                    draggedNode = n;
                    selectedNode = n;
                    dragOffsetX = e.getX() - n.getX();
                    dragOffsetY = e.getY() - n.getY();
                    updateInspector(selectedNode);
                    render();
                    break;
                }
            }
        });

        canvas.setOnMouseDragged(e -> {
            if (draggedNode != null) {
                draggedNode.setX(Math.max(40, Math.min(canvas.getWidth() - 40, e.getX() - dragOffsetX)));
                draggedNode.setY(Math.max(40, Math.min(canvas.getHeight() - 40, e.getY() - dragOffsetY)));
                render();
            }
        });

        canvas.setOnMouseReleased(e -> draggedNode = null);
    }

    /**
     * Main 2D Render Pipeline: Grid lines, links, animated packets, nodes, and HUD.
     */
    private void render() {
        GraphicsContext gc = canvas.getGraphicsContext2D();
        double w = canvas.getWidth();
        double h = canvas.getHeight();

        // 1. Dark CAD-style grid background
        gc.setFill(Color.web("#0e1117"));
        gc.fillRect(0, 0, w, h);

        gc.setStroke(Color.web("#171b26"));
        gc.setLineWidth(1.0);
        for (double x = 0; x < w; x += 40) {
            gc.strokeLine(x, 0, x, h);
        }
        for (double y = 0; y < h; y += 40) {
            gc.strokeLine(0, y, w, y);
        }

        // 2. Render Topology Links
        for (Link link : links) {
            double sx = link.source.getX();
            double sy = link.source.getY();
            double tx = link.target.getX();
            double ty = link.target.getY();

            // Link shadow/glow
            gc.setStroke(Color.web("#00e5ff", 0.15));
            gc.setLineWidth(4.0);
            gc.strokeLine(sx, sy, tx, ty);

            // Core link line
            gc.setStroke(Color.web("#263248"));
            gc.setLineWidth(2.0);
            gc.strokeLine(sx, sy, tx, ty);

            // Link delay / bandwidth label at midpoint
            double midX = (sx + tx) / 2;
            double midY = (sy + ty) / 2;
            gc.setFill(Color.web("#141822"));
            gc.fillRoundRect(midX - 35, midY - 9, 70, 18, 4, 4);
            gc.setStroke(Color.web("#2d374d"));
            gc.strokeRoundRect(midX - 35, midY - 9, 70, 18, 4, 4);

            gc.setFill(Color.web("#7dd3fc"));
            gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 9));
            gc.fillText(link.label, midX - 30, midY + 4);
        }

        // 3. Render Animated Data Packets
        for (AnimatedPacket p : packets) {
            double sx = p.link.source.getX();
            double sy = p.link.source.getY();
            double tx = p.link.target.getX();
            double ty = p.link.target.getY();

            double px = sx + (tx - sx) * p.progress;
            double py = sy + (ty - sy) * p.progress;

            // Packet pulse dot
            gc.setFill(Color.web("#00e5ff"));
            gc.fillOval(px - 4, py - 4, 8, 8);
            gc.setFill(Color.web("#ffffff"));
            gc.fillOval(px - 2, py - 2, 4, 4);
        }

        // 4. Render Nodes
        for (TopologyNode n : nodes) {
            renderNode(gc, n);
        }

        // 5. Selected Node HUD Bounding Box
        if (selectedNode != null) {
            gc.setStroke(Color.web("#00e5ff"));
            gc.setLineWidth(1.5);
            gc.setLineDashes(4, 4);
            gc.strokeRoundRect(selectedNode.getX() - 55, selectedNode.getY() - 35, 110, 70, 8, 8);
            gc.setLineDashes(null);
        }
    }

    private void renderNode(GraphicsContext gc, TopologyNode n) {
        double x = n.getX();
        double y = n.getY();

        switch (n.getType()) {
            case CLIENT:
                // Client workstation block
                gc.setFill(Color.web("#1e293b"));
                gc.fillRoundRect(x - 40, y - 24, 80, 48, 6, 6);
                gc.setStroke(Color.web("#38bdf8"));
                gc.setLineWidth(1.5);
                gc.strokeRoundRect(x - 40, y - 24, 80, 48, 6, 6);

                gc.setFill(Color.web("#38bdf8"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans", javafx.scene.text.FontWeight.BOLD, 10));
                gc.fillText("[ CLIENT ]", x - 26, y - 6);
                gc.setFill(Color.web("#94a3b8"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans", 9));
                gc.fillText("Traffic Source", x - 28, y + 10);
                break;

            case LOAD_BALANCER:
                // Load Balancer Dispatcher Diamond/Hexagon Chassis
                gc.setFill(Color.web("#0f2c42"));
                gc.fillRoundRect(x - 50, y - 28, 100, 56, 8, 8);
                gc.setStroke(Color.web("#00e5ff"));
                gc.setLineWidth(2.0);
                gc.strokeRoundRect(x - 50, y - 28, 100, 56, 8, 8);

                gc.setFill(Color.web("#00e5ff"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans", javafx.scene.text.FontWeight.BOLD, 10));
                gc.fillText("JPLB CORE", x - 28, y - 8);

                gc.setFill(Color.web("#38bdf8"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 8));
                gc.fillText("VIP: 10.0.0.1", x - 30, y + 6);
                String algoText = (algoSelector != null && algoSelector.getValue() != null)
                        ? algoSelector.getValue().split(" ")[0] : "P2C-EWMA";
                gc.fillText(algoText, x - 28, y + 18);
                break;

            case CLOUD_REGION:
                // Cloud Region Pill
                gc.setFill(Color.web("#261c38"));
                gc.fillRoundRect(x - 45, y - 22, 90, 44, 12, 12);
                gc.setStroke(Color.web("#c084fc"));
                gc.setLineWidth(1.5);
                gc.strokeRoundRect(x - 45, y - 22, 90, 44, 12, 12);

                gc.setFill(Color.web("#e9d5ff"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans", javafx.scene.text.FontWeight.BOLD, 9));
                gc.fillText("CLOUD REGION", x - 35, y - 4);
                gc.setFill(Color.web("#c084fc"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 8));
                gc.fillText(n.getRegion(), x - 25, y + 10);
                break;

            case SERVER:
                // Rack Server Chassis with miniature CPU utilization bar
                gc.setFill(Color.web("#181d29"));
                gc.fillRoundRect(x - 48, y - 26, 96, 52, 6, 6);

                Color borderColor = n.getStatus().equals("ACTIVE") ? Color.web("#22c55e") :
                        (n.getStatus().equals("BUSY") ? Color.web("#eab308") : Color.web("#ef4444"));
                gc.setStroke(borderColor);
                gc.setLineWidth(1.5);
                gc.strokeRoundRect(x - 48, y - 26, 96, 52, 6, 6);

                // LED status light
                gc.setFill(borderColor);
                gc.fillOval(x - 42, y - 18, 6, 6);

                // Server Name & Specs
                gc.setFill(Color.web("#f8fafc"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans", javafx.scene.text.FontWeight.BOLD, 9));
                gc.fillText(n.getName(), x - 32, y - 12);

                gc.setFill(Color.web("#94a3b8"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 8));
                gc.fillText(n.getCores() + "c / " + (int) n.getRamGb() + "G", x - 32, y);

                // Miniature CPU load bar inside server box
                double load = n.getCurrentLoadPercent();
                gc.setFill(Color.web("#0f172a"));
                gc.fillRect(x - 40, y + 6, 80, 7);

                Color barColor = load > 80.0 ? Color.web("#ef4444") : (load > 55.0 ? Color.web("#eab308") : Color.web("#22c55e"));
                gc.setFill(barColor);
                gc.fillRect(x - 40, y + 6, (80 * (load / 100.0)), 7);

                gc.setFill(Color.web("#e2e8f0"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 7));
                gc.fillText(String.format("%.0f%%", load), x + 16, y + 21);
                break;
        }
    }
}
