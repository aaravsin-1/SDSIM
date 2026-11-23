package submission.gui;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import submission.*;
import submission.db.*;

import java.sql.SQLException;
import java.util.*;
import java.util.function.Consumer;

/**
 * GNS3-style Interactive Network & Server Topology Studio.
 * Full CAD canvas functionality:
 * - Left-click to inspect, configure, or drag nodes.
 * - Double-click or Right-click to open comprehensive Hardware Configuration Dialog.
 * - Right-click Context Menu on Nodes, Links, and empty Canvas.
 * - Interactive Cable/Link Connect Tool with rubber-band wire stretching.
 * - Two simulation execution modes:
 *     1. Live Continuous Simulation (Play / Pause / Stop with real animated packet dispatch).
 *     2. Batch Discrete-Event Engine Benchmark (Zero mock data, exact queuing physics).
 * - Full two-way SQLite synchronization with FleetManager.
 */
public class TopologyCanvasView extends BorderPane {

    private final Canvas canvas;
    private final List<TopologyNode> nodes = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final List<AnimatedPacket> packets = new ArrayList<>();

    private TopologyNode selectedNode = null;
    private Link selectedLink = null;
    private TopologyNode draggedNode = null;
    private double dragOffsetX, dragOffsetY;

    // Mouse tracking for cable rubber-banding
    private double currentMouseX = 0.0;
    private double currentMouseY = 0.0;

    // Cable Connection Tool State
    private boolean isConnectingLink = false;
    private TopologyNode connectSourceNode = null;
    private final ToggleButton btnCableTool = new ToggleButton("Cable Connect Tool");
    private ContextMenu activeContextMenu = null;

    private void hideActiveContextMenu() {
        if (activeContextMenu != null) {
            activeContextMenu.hide();
            activeContextMenu = null;
        }
    }

    private void showContextMenu(ContextMenu menu, double screenX, double screenY) {
        hideActiveContextMenu();
        activeContextMenu = menu;
        menu.setAutoHide(true);
        menu.setHideOnEscape(true);
        menu.setOnHidden(ev -> {
            if (activeContextMenu == menu) {
                activeContextMenu = null;
            }
        });
        menu.show(canvas, screenX, screenY);
    }

    // Simulation Controls
    private final ComboBox<String> algoSelector = new ComboBox<>();
    private final ComboBox<String> cbLoadProfile = new ComboBox<>();
    private final TextField tfRequestCount = new TextField("500");
    private final Button btnRunBatchSim = new Button("Run Benchmark Batch");
    private final ProgressBar simProgress = new ProgressBar(0.0);
    private boolean isBatchSimulating = false;

    // Simulation Results HUD Bar & Tab Navigation
    private final HBox resultsHud = new HBox(10);
    private final Label lblHudMetrics = new Label("Ready to run discrete-event simulation.");
    private final Button btnViewTelemetry = new Button("View Full Telemetry Charts ->");
    private Consumer<Integer> tabNavigator;
    private Consumer<LiveTelemetrySnapshot> onLiveTelemetry;
    private Runnable onLiveStopped;

    public void setOnLiveTelemetry(Consumer<LiveTelemetrySnapshot> callback) {
        this.onLiveTelemetry = callback;
    }

    public void setOnLiveStopped(Runnable callback) {
        this.onLiveStopped = callback;
    }

    // Live Continuous Simulation Controls
    private final ToggleButton btnLivePlayPause = new ToggleButton("Play Live");
    private final Button btnLiveStop = new Button("Stop Live");
    private final Slider sliderLiveRate = new Slider(10, 200, 100);
    private final Label lblLiveRate = new Label("100% Throttle");
    private final Label lblLiveMetrics = new Label("LIVE TRAFFIC: IDLE");
    private boolean isLiveRunning = false;
    private AnimationTimer liveTimer;
    private final Map<String, Double> clientAccumulators = new HashMap<>();
    private final Map<String, Double> serverWorkAccumulators = new HashMap<>();
    private final Map<String, Integer> windowCompletedByServer = new HashMap<>(); // Weights for request-level percentiles
    private int liveTotalDispatched = 0;
    private int liveTotalCompleted = 0;
    private int liveTotalDropped = 0;
    private long liveStartNano = 0;
    private long lastSnapshotNano = 0;
    private int windowDispatched = 0;
    private int windowCompleted = 0;
    private int windowDropped = 0;
    private final Random liveRng = new Random(42);
    private LoadBalancingAlgorithm liveAlgo = null;
    private String lastSelectedAlgoName = null;

    private LoadBalancingAlgorithm getActiveLiveAlgorithm() {
        String algoName = algoSelector.getValue();
        if (liveAlgo == null || !Objects.equals(algoName, lastSelectedAlgoName)) {
            liveAlgo = getSelectedAlgorithm();
            lastSelectedAlgoName = algoName;
        }
        return liveAlgo;
    }

    // Node & Link Inspector Controls
    private final Label inspectorTitle = new Label("OBJECT INSPECTOR");
    private final VBox propList = new VBox(6);
    private final Label inspectorIdVal = new Label("-");
    private final Label inspectorNameVal = new Label("-");
    private final Label inspectorTypeVal = new Label("-");
    private final Label inspectorRegionVal = new Label("-");
    private final Label inspectorIpVal = new Label("-");
    private final Label inspectorCoresVal = new Label("-");
    private final Label inspectorClockVal = new Label("-");
    private final Label inspectorRamVal = new Label("-");
    private final Label inspectorQueueVal = new Label("-");
    private final Label inspectorStatusVal = new Label("-");
    private final Label inspectorCompletedVal = new Label("-");
    private final Label inspectorDroppedVal = new Label("-");
    private final ProgressBar inspectorLoadBar = new ProgressBar(0.0);
    private final Button btnConfigureSelected = new Button("Configure Selected...");
    private final HBox nodeStateButtons = new HBox(6);
    private final Button btnStartNode = new Button("Start");
    private final Button btnDrainNode = new Button("Drain");
    private final Button btnStopNode = new Button("Stop");
    private final Button btnDeleteSelected = new Button("Delete Node");

    private final ServerDAO serverDao = new ServerDAOImpl(DatabaseManager.getInstance());
    private final BenchmarkRunDAO runDao = new BenchmarkRunDAOImpl(DatabaseManager.getInstance());
    private final TopologyDAO topologyDao = new TopologyDAOImpl(DatabaseManager.getInstance());
    private Consumer<SimulationStats> onSimulationCompleteCallback;
    private Consumer<String> loggerCallback;
    private Runnable onFleetModifiedCallback;

    /**
     * Network Cable Link between two infrastructure nodes.
     */
    public static class Link {
        public final TopologyNode source;
        public final TopologyNode target;
        public double bandwidthGbps;
        public double latencyMs;
        public double latencyOverrideMs = -1.0;
        public double packetLossPercent = 0.0;
        public boolean isUp = true;
        public int packetsRouted;

        public Link(TopologyNode source, TopologyNode target, double bandwidthGbps) {
            this.source = source;
            this.target = target;
            this.bandwidthGbps = bandwidthGbps;
            this.packetsRouted = 0;
            recalculateLatency();
        }

        public void recalculateLatency() {
            if (latencyOverrideMs >= 0.0) {
                this.latencyMs = latencyOverrideMs;
            } else if (source.getLocation() != null && target.getLocation() != null) {
                this.latencyMs = source.getLocation().propagationDelaySeconds(target.getLocation()) * 1000.0;
            } else {
                this.latencyMs = 0.5;
            }
        }

        public String getLabel() {
            if (!isUp) return "LINK DOWN";
            return String.format("%.1fms / %.0fG", latencyMs, bandwidthGbps);
        }

        public boolean containsPoint(double px, double py) {
            double x1 = source.getX(), y1 = source.getY();
            double x2 = target.getX(), y2 = target.getY();
            double lineDist = Math.hypot(x2 - x1, y2 - y1);
            if (lineDist == 0) return false;
            double d = Math.abs((y2 - y1) * px - (x2 - x1) * py + x2 * y1 - y2 * x1) / lineDist;
            boolean withinX = px >= Math.min(x1, x2) - 8 && px <= Math.max(x1, x2) + 8;
            boolean withinY = py >= Math.min(y1, y2) - 8 && py <= Math.max(y1, y2) + 8;
            return d <= 8.0 && withinX && withinY;
        }
    }

    /**
     * Dynamic visual packet traveling across a link.
     */
    private static class AnimatedPacket {
        public final Link link;
        public double progress;
        public final double speed;
        public final boolean isReturnPacket;
        public final boolean isDropped;

        public AnimatedPacket(Link link, double speed, boolean isReturnPacket, boolean isDropped) {
            this.link = link;
            this.progress = 0.0;
            this.speed = speed;
            this.isReturnPacket = isReturnPacket;
            this.isDropped = isDropped;
        }
    }

    public TopologyCanvasView() {
        canvas = new Canvas(1100, 680);
        Pane canvasPane = new Pane(canvas);
        canvasPane.setStyle("-fx-background-color: #ffffff;");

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
        setupLiveSimulationTimer();
    }

    public void setOnSimulationComplete(Consumer<SimulationStats> callback) {
        this.onSimulationCompleteCallback = callback;
    }

    public void setLogger(Consumer<String> logger) {
        this.loggerCallback = logger;
    }

    public void setOnFleetModified(Runnable callback) {
        this.onFleetModifiedCallback = callback;
    }

    public void setTabNavigator(Consumer<Integer> tabNavigator) {
        this.tabNavigator = tabNavigator;
    }

    private void notifyFleetModified() {
        if (onFleetModifiedCallback != null) {
            onFleetModifiedCallback.run();
        }
    }

    private void log(String msg) {
        if (loggerCallback != null) {
            loggerCallback.accept(msg);
        } else {
            System.out.println(msg);
        }
    }

    private VBox createTopControlToolbar() {
        VBox container = new VBox(6);
        container.setStyle("-fx-background-color: #dce7f0; -fx-border-color: #b8cddc; -fx-border-width: 0 0 1 0; -fx-padding: 6 12 6 12;");

        // Row 1: 3-Step Guided Workflow Bar
        HBox workflowRow = new HBox(8);
        workflowRow.setAlignment(Pos.CENTER_LEFT);

        // STEP 1: Topology Design
        HBox step1Box = new HBox(6);
        step1Box.setAlignment(Pos.CENTER_LEFT);
        Label step1Badge = new Label("STEP 1: TOPOLOGY");
        step1Badge.getStyleClass().add("step-badge");

        btnCableTool.setStyle("-fx-font-weight: bold;");
        btnCableTool.setOnAction(e -> {
            isConnectingLink = btnCableTool.isSelected();
            connectSourceNode = null;
            if (isConnectingLink) {
                canvas.setCursor(Cursor.CROSSHAIR);
                btnCableTool.setText("Click Source Node...");
            } else {
                canvas.setCursor(Cursor.DEFAULT);
                btnCableTool.setText("Cable Connect Tool");
            }
            render();
        });

        MenuButton btnTopologyPresets = new MenuButton("Cluster Presets");
        MenuItem mDefault = new MenuItem("Standard 4-Node Cluster");
        mDefault.setOnAction(e -> initDefaultTopology());
        MenuItem mAws = new MenuItem("AWS Multi-Region Mesh");
        mAws.setOnAction(e -> initAwsFleetTopology());
        MenuItem mEnt = new MenuItem("Enterprise 8-Node Fleet");
        mEnt.setOnAction(e -> initEnterpriseTopology());
        MenuItem mClear = new MenuItem("Clear All Canvas");
        mClear.setOnAction(e -> clearTopology());
        btnTopologyPresets.getItems().addAll(mDefault, mAws, mEnt, new SeparatorMenuItem(), mClear);

        step1Box.getChildren().addAll(step1Badge, btnCableTool, btnTopologyPresets);

        // STEP 2: Workload & Algorithm
        HBox step2Box = new HBox(6);
        step2Box.setAlignment(Pos.CENTER_LEFT);
        Label step2Badge = new Label("STEP 2: WORKLOAD");
        step2Badge.getStyleClass().add("step-badge");

        algoSelector.getItems().clear();
        algoSelector.getItems().addAll(
                "Peak EWMA P2C (SOTA)",
                "HPX Adaptive Work-Stealing (SOTA)",
                "Predictive Latency Gradient PLGO (SOTA)",
                "Least Connections",
                "Weighted Round Robin",
                "Round Robin"
        );
        algoSelector.setValue("Peak EWMA P2C (SOTA)");
        algoSelector.setOnAction(e -> {
            liveAlgo = null;
            lastSelectedAlgoName = null;
            render();
        });

        cbLoadProfile.getItems().clear();
        cbLoadProfile.getItems().addAll(
                "Canonical Measured Mix (13.135 RC-MC, 4,000 r/s)",
                "Client Rates (Paced)",
                "Moderate Load (1,500 r/s)",
                "High Concurrency (3,000 r/s)",
                "Saturation Stress (6,000 r/s)",
                "Uncapped Hardware Burst"
        );
        cbLoadProfile.setValue("Canonical Measured Mix (13.135 RC-MC, 4,000 r/s)");

        tfRequestCount.setPrefWidth(72);
        tfRequestCount.setPromptText("1-1000000");

        // Preset volume buttons
        HBox volumePresetPills = new HBox(3);
        volumePresetPills.setAlignment(Pos.CENTER_LEFT);
        String[] pillLabels = {"1k", "10k", "50k", "100k", "500k", "1M"};
        String[] pillValues = {"1000", "10000", "50000", "100000", "500000", "1000000"};
        for (int i = 0; i < pillLabels.length; i++) {
            final String val = pillValues[i];
            Button pill = new Button(pillLabels[i]);
            pill.getStyleClass().add("preset-pill");
            pill.setOnAction(e -> tfRequestCount.setText(val));
            volumePresetPills.getChildren().add(pill);
        }

        step2Box.getChildren().addAll(step2Badge, algoSelector, cbLoadProfile, new Label("Requests:"), tfRequestCount, volumePresetPills);

        // STEP 3: Execute Benchmark
        HBox step3Box = new HBox(6);
        step3Box.setAlignment(Pos.CENTER_LEFT);
        Label step3Badge = new Label("STEP 3: EXECUTE");
        step3Badge.getStyleClass().add("step-badge");

        btnRunBatchSim.getStyleClass().add("button-primary");
        btnRunBatchSim.setStyle("-fx-font-size: 11px; -fx-padding: 4 12 4 12; -fx-font-weight: bold;");
        btnRunBatchSim.setOnAction(e -> runBatchSimulation());

        simProgress.setPrefWidth(85);

        step3Box.getChildren().addAll(step3Badge, btnRunBatchSim, simProgress);

        Region spacerWorkflow = new Region();
        HBox.setHgrow(spacerWorkflow, Priority.ALWAYS);

        Button btnSyncDb = new Button("Sync DB");
        btnSyncDb.setOnAction(e -> syncTopologyToDatabase());

        Button btnLoadDb = new Button("Load DB");
        btnLoadDb.setOnAction(e -> syncFromDatabase());

        workflowRow.getChildren().addAll(
                step1Box,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                step2Box,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                step3Box,
                spacerWorkflow,
                btnLoadDb, btnSyncDb
        );

        // Row 2: Live Engine & Dynamic Rates
        HBox liveRow = new HBox(10);
        liveRow.setAlignment(Pos.CENTER_LEFT);
        liveRow.setStyle("-fx-background-color: #ecf3f9; -fx-padding: 3 8 3 8; -fx-border-color: #cbd5e1; -fx-border-width: 1; -fx-background-radius: 3;");

        btnLivePlayPause.getStyleClass().add("button-success");
        btnLivePlayPause.setOnAction(e -> toggleLiveSimulation());

        btnLiveStop.getStyleClass().add("button-danger");
        btnLiveStop.setOnAction(e -> stopLiveSimulation());

        sliderLiveRate.setPrefWidth(120);
        sliderLiveRate.valueProperty().addListener((obs, oldV, newV) -> {
            updateLiveThrottleLabel();
        });

        lblLiveMetrics.setStyle("-fx-font-family: 'DejaVu Sans Mono', monospace; -fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #005a9c;");

        Button btnViewLiveGrafana = new Button("Live Telemetry Charts ->");
        btnViewLiveGrafana.getStyleClass().add("button-primary");
        btnViewLiveGrafana.setStyle("-fx-font-size: 11px; -fx-padding: 3 10 3 10; -fx-font-weight: bold;");
        btnViewLiveGrafana.setOnAction(e -> {
            if (tabNavigator != null) tabNavigator.accept(2);
        });

        Region spacerLive = new Region();
        HBox.setHgrow(spacerLive, Priority.ALWAYS);

        liveRow.getChildren().addAll(
                new Label("LIVE ENGINE:"),
                btnLivePlayPause, btnLiveStop,
                new Label("Client Throttle:"), sliderLiveRate, lblLiveRate,
                spacerLive,
                lblLiveMetrics,
                btnViewLiveGrafana
        );

        // Row 3: Instant Post-Simulation Results HUD
        resultsHud.setAlignment(Pos.CENTER_LEFT);
        resultsHud.getStyleClass().add("hud-bar");

        Label hudTitle = new Label("LATEST BENCHMARK HUD:");
        hudTitle.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #166534;");

        lblHudMetrics.setStyle("-fx-font-family: 'DejaVu Sans Mono', monospace; -fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #15803d;");
        lblHudMetrics.setText("Select volume above (up to 1,000,000 requests) and click 'Run Benchmark Batch'.");

        btnViewTelemetry.getStyleClass().add("button-primary");
        btnViewTelemetry.setStyle("-fx-font-size: 11px; -fx-padding: 3 10 3 10;");
        btnViewTelemetry.setOnAction(e -> {
            if (tabNavigator != null) {
                tabNavigator.accept(2); // Index 2 is Tab 3: Telemetry & Analytics
            }
        });

        Region spacerHud = new Region();
        HBox.setHgrow(spacerHud, Priority.ALWAYS);

        resultsHud.getChildren().addAll(hudTitle, lblHudMetrics, spacerHud, btnViewTelemetry);

        container.getChildren().addAll(workflowRow, liveRow, resultsHud);
        return container;
    }

    private VBox createLeftPalette() {
        VBox palette = new VBox(8);
        palette.setPadding(new Insets(10));
        palette.setPrefWidth(200);
        palette.setStyle("-fx-background-color: #f8fafc; -fx-border-color: #b8cddc; -fx-border-width: 0 1 0 0;");

        Label header = new Label("EQUIPMENT PALETTE");
        header.setStyle("-fx-font-weight: bold; -fx-text-fill: #005a9c; -fx-font-size: 11px;");

        // Equipment buttons
        Button btnAddGenServer = new Button("+ Server: General (8c/32G)");
        btnAddGenServer.setMaxWidth(Double.MAX_VALUE);
        btnAddGenServer.setOnAction(e -> addServerNodePreset("General"));

        Button btnAddCpuServer = new Button("+ Server: Compute (32c/64G)");
        btnAddCpuServer.setMaxWidth(Double.MAX_VALUE);
        btnAddCpuServer.setOnAction(e -> addServerNodePreset("Compute"));

        Button btnAddMemServer = new Button("+ Server: Memory (16c/128G)");
        btnAddMemServer.setMaxWidth(Double.MAX_VALUE);
        btnAddMemServer.setOnAction(e -> addServerNodePreset("Memory"));

        Button btnAddLb = new Button("+ SDSim Load Balancer");
        btnAddLb.setMaxWidth(Double.MAX_VALUE);
        btnAddLb.setOnAction(e -> addLoadBalancerNode());

        Button btnAddClient = new Button("+ Client Generator");
        btnAddClient.setMaxWidth(Double.MAX_VALUE);
        btnAddClient.setOnAction(e -> addClientNode());

        Button btnAddGateway = new Button("+ Cloud Region Router");
        btnAddGateway.setMaxWidth(Double.MAX_VALUE);
        btnAddGateway.setOnAction(e -> addCloudRegionNode());

        // Topologies
        Button btnPresetDefault = new Button("Standard 4-Node Cluster");
        btnPresetDefault.setMaxWidth(Double.MAX_VALUE);
        btnPresetDefault.setOnAction(e -> initDefaultTopology());

        Button btnPresetAws = new Button("AWS Multi-Region Mesh");
        btnPresetAws.setMaxWidth(Double.MAX_VALUE);
        btnPresetAws.setOnAction(e -> initAwsFleetTopology());

        Button btnPresetEnterprise = new Button("Enterprise 8-Node Fleet");
        btnPresetEnterprise.setMaxWidth(Double.MAX_VALUE);
        btnPresetEnterprise.setOnAction(e -> initEnterpriseTopology());

        Button btnClear = new Button("Clear All Canvas");
        btnClear.setMaxWidth(Double.MAX_VALUE);
        btnClear.getStyleClass().add("button-danger");
        btnClear.setOnAction(e -> clearTopology());

        palette.getChildren().addAll(
                header, new Separator(),
                new Label("HARDWARE APPLIANCES:"),
                btnAddGenServer, btnAddCpuServer, btnAddMemServer,
                btnAddLb, btnAddClient, btnAddGateway,
                new Separator(),
                new Label("TOPOLOGY PRESETS:"),
                btnPresetDefault, btnPresetAws, btnPresetEnterprise,
                new Separator(),
                btnClear
        );
        return palette;
    }

    private VBox createRightInspector() {
        VBox inspector = new VBox(8);
        inspector.setPadding(new Insets(10));
        inspector.setPrefWidth(260);
        inspector.setStyle("-fx-background-color: #f8fafc; -fx-border-color: #b8cddc; -fx-border-width: 0 0 0 1;");

        inspectorTitle.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 12px; -fx-text-fill: #005a9c; -fx-font-weight: bold;");

        // Card 1: Device Identity & Location
        VBox cardIdentity = new VBox(4);
        cardIdentity.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cbd5e1; -fx-border-width: 1; -fx-padding: 8; -fx-background-radius: 3;");
        Label lblIdHeader = new Label("DEVICE IDENTITY & LOCATION");
        lblIdHeader.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #005a9c; -fx-padding: 0 0 4 0; -fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0;");
        cardIdentity.getChildren().addAll(
                lblIdHeader,
                makePropertyRow("ID:", inspectorIdVal),
                makePropertyRow("Name:", inspectorNameVal),
                makePropertyRow("Type:", inspectorTypeVal),
                makePropertyRow("Location:", inspectorRegionVal),
                makePropertyRow("IP Address:", inspectorIpVal)
        );

        // Card 2: Hardware Capacity
        VBox cardHardware = new VBox(4);
        cardHardware.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cbd5e1; -fx-border-width: 1; -fx-padding: 8; -fx-background-radius: 3;");
        Label lblHwHeader = new Label("HARDWARE SPECIFICATIONS");
        lblHwHeader.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #005a9c; -fx-padding: 0 0 4 0; -fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0;");
        cardHardware.getChildren().addAll(
                lblHwHeader,
                makePropertyRow("vCPU Cores:", inspectorCoresVal),
                makePropertyRow("Clock Speed:", inspectorClockVal),
                makePropertyRow("RAM Size:", inspectorRamVal),
                makePropertyRow("Queue Limit:", inspectorQueueVal)
        );

        // Card 3: Telemetry & Status
        VBox cardTelemetry = new VBox(4);
        cardTelemetry.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cbd5e1; -fx-border-width: 1; -fx-padding: 8; -fx-background-radius: 3;");
        Label lblTelHeader = new Label("OPERATIONAL TELEMETRY");
        lblTelHeader.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #005a9c; -fx-padding: 0 0 4 0; -fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0;");

        Label loadLabel = new Label("Core Utilization Load:");
        loadLabel.setStyle("-fx-font-size: 10px; -fx-text-fill: #475569; -fx-font-weight: bold;");
        inspectorLoadBar.setMaxWidth(Double.MAX_VALUE);
        inspectorLoadBar.getStyleClass().add("hardware-bar");

        cardTelemetry.getChildren().addAll(
                lblTelHeader,
                makePropertyRow("State:", inspectorStatusVal),
                makePropertyRow("Completed:", inspectorCompletedVal),
                makePropertyRow("Dropped:", inspectorDroppedVal),
                loadLabel, inspectorLoadBar
        );

        // Card 4: Device Lifecycle Actions
        VBox cardActions = new VBox(6);
        cardActions.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cbd5e1; -fx-border-width: 1; -fx-padding: 8; -fx-background-radius: 3;");
        Label lblActHeader = new Label("DEVICE LIFECYCLE ACTIONS");
        lblActHeader.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #005a9c; -fx-padding: 0 0 4 0; -fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0;");

        btnConfigureSelected.setMaxWidth(Double.MAX_VALUE);
        btnConfigureSelected.getStyleClass().add("button-primary");
        btnConfigureSelected.setOnAction(e -> {
            if (selectedNode != null) {
                openNodeConfigurationDialog(selectedNode);
            } else if (selectedLink != null) {
                openLinkConfigurationDialog(selectedLink);
            }
        });

        btnStartNode.getStyleClass().add("button-success");
        btnStartNode.setOnAction(e -> {
            if (selectedNode != null) {
                selectedNode.setStatus("ACTIVE");
                updateInspector(selectedNode);
                render();
                autoSaveNodeToDb(selectedNode);
            }
        });

        btnDrainNode.setOnAction(e -> {
            if (selectedNode != null) {
                selectedNode.setStatus("DRAINING");
                updateInspector(selectedNode);
                render();
                autoSaveNodeToDb(selectedNode);
            }
        });

        btnStopNode.getStyleClass().add("button-danger");
        btnStopNode.setOnAction(e -> {
            if (selectedNode != null) {
                selectedNode.setStatus("OFFLINE");
                updateInspector(selectedNode);
                render();
                autoSaveNodeToDb(selectedNode);
            }
        });

        btnDeleteSelected.setMaxWidth(Double.MAX_VALUE);
        btnDeleteSelected.getStyleClass().add("button-danger");
        btnDeleteSelected.setOnAction(e -> deleteSelected());

        nodeStateButtons.getChildren().clear();
        nodeStateButtons.getChildren().addAll(btnStartNode, btnDrainNode, btnStopNode);
        nodeStateButtons.setAlignment(Pos.CENTER);

        cardActions.getChildren().addAll(
                lblActHeader,
                btnConfigureSelected,
                new Label("Quick State Action:"),
                nodeStateButtons,
                btnDeleteSelected
        );

        ScrollPane scrollInspector = new ScrollPane();
        scrollInspector.setFitToWidth(true);
        scrollInspector.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox scrollContent = new VBox(8, inspectorTitle, cardIdentity, cardHardware, cardTelemetry, cardActions);
        scrollInspector.setContent(scrollContent);
        VBox.setVgrow(scrollInspector, Priority.ALWAYS);

        inspector.getChildren().add(scrollInspector);
        return inspector;
    }

    private HBox makePropertyRow(String labelText, Label valLabel) {
        HBox row = new HBox(6);
        Label lbl = new Label(labelText);
        lbl.setStyle("-fx-font-size: 11px; -fx-text-fill: #475569; -fx-font-weight: bold;");
        valLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #1e293b;");
        row.getChildren().addAll(lbl, valLabel);
        return row;
    }

    private void updateInspector(TopologyNode node) {
        if (node == null) {
            if (selectedLink != null) {
                updateLinkInspector(selectedLink);
                return;
            }
            inspectorTitle.setText("OBJECT INSPECTOR");
            inspectorIdVal.setText("-");
            inspectorNameVal.setText("-");
            inspectorTypeVal.setText("-");
            inspectorRegionVal.setText("-");
            inspectorIpVal.setText("-");
            inspectorCoresVal.setText("-");
            inspectorClockVal.setText("-");
            inspectorRamVal.setText("-");
            inspectorQueueVal.setText("-");
            inspectorStatusVal.setText("-");
            inspectorCompletedVal.setText("-");
            inspectorDroppedVal.setText("-");
            inspectorLoadBar.setProgress(0.0);
            btnConfigureSelected.setDisable(true);
            btnStartNode.setDisable(true);
            btnDrainNode.setDisable(true);
            btnStopNode.setDisable(true);
            btnDeleteSelected.setDisable(true);
            return;
        }

        btnConfigureSelected.setDisable(false);
        btnDeleteSelected.setDisable(false);

        boolean isServer = node.getType() == TopologyNode.NodeType.SERVER;
        boolean isClient = node.getType() == TopologyNode.NodeType.CLIENT;
        btnStartNode.setDisable(!isServer && !isClient);
        btnDrainNode.setDisable(!isServer);
        btnStopNode.setDisable(!isServer && !isClient);

        inspectorIdVal.setText(node.getId());
        inspectorNameVal.setText(node.getName());
        inspectorRegionVal.setText(node.getLocation().name() + " (" + node.getLocation().awsRegionCode + ")");

        if (node.getType() == TopologyNode.NodeType.CLIENT) {
            inspectorTitle.setText("CLIENT HOST: " + node.getName());
            inspectorTypeVal.setText("Traffic Generator (Client Host)");
            inspectorIpVal.setText(node.getIpAddress() + " [Public WAN IP]");
            inspectorCoresVal.setText(String.format("%.0f req/s Egress Rate", node.getClientRateRps()));
            inspectorClockVal.setText("Workload: " + node.getWorkloadType());
            inspectorRamVal.setText(String.format("%.0f MB RAM / Req", node.getRequestRamMb()));
            inspectorQueueVal.setText(String.format("%.0f Complexity Cycles", node.getRequestComplexity()));
            inspectorStatusVal.setText(node.getStatus());
            inspectorCompletedVal.setText(String.valueOf(node.getTotalCompleted()));
            inspectorDroppedVal.setText(String.valueOf(node.getTotalDropped()));
            double activeRate = getActiveClientsAggregateRate();
            double share = ("ACTIVE".equalsIgnoreCase(node.getStatus()) && activeRate > 0)
                    ? (node.getClientRateRps() / activeRate) * 100.0 : 0.0;
            inspectorLoadBar.setProgress(share / 100.0);
        } else if (node.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
            inspectorTitle.setText("APPLIANCE: " + node.getName());
            inspectorTypeVal.setText("Hardware Load Balancer (SDSim Core Appliance)");
            inspectorIpVal.setText(node.getIpAddress() + " [Virtual IP VIP]");
            inspectorCoresVal.setText("16 vCPUs (Dual Xeon)");
            inspectorClockVal.setText("3500 MHz Hardware ASIC");
            inspectorRamVal.setText("64.0 GB ECC Buffered");
            inspectorQueueVal.setText("20000 reqs [L4/L7 Buffer]");
            inspectorStatusVal.setText("ONLINE");
            inspectorCompletedVal.setText(String.valueOf(node.getTotalCompleted()));
            inspectorDroppedVal.setText(String.valueOf(node.getTotalDropped()));
            inspectorLoadBar.setProgress(0.15);
        } else if (node.getType() == TopologyNode.NodeType.CLOUD_REGION) {
            inspectorTitle.setText("GATEWAY: " + node.getName());
            inspectorTypeVal.setText("Regional Cloud Gateway Router");
            inspectorIpVal.setText(node.getIpAddress() + " [Gateway VIP]");
            inspectorCoresVal.setText("N/A (Optical Fabric)");
            inspectorClockVal.setText("N/A");
            inspectorRamVal.setText("N/A");
            inspectorQueueVal.setText("Unlimited Optical Routing");
            inspectorStatusVal.setText("ROUTING");
            inspectorCompletedVal.setText(String.valueOf(node.getTotalCompleted()));
            inspectorDroppedVal.setText(String.valueOf(node.getTotalDropped()));
            inspectorLoadBar.setProgress(0.0);
        } else {
            // Compute Server
            inspectorTitle.setText("COMPUTE SERVER: " + node.getName());
            inspectorTypeVal.setText("Backend Real Server");
            inspectorIpVal.setText(node.getIpAddress() + ":" + node.getPort());
            inspectorCoresVal.setText(node.getCores() + " vCPUs");
            inspectorClockVal.setText(String.format("%.0f MHz", node.getClockSpeedMhz()));
            inspectorRamVal.setText(String.format("%.0f GB", node.getRamGb()));
            inspectorQueueVal.setText(node.getQueueLimit() + " reqs");
            inspectorStatusVal.setText(node.getStatus());
            inspectorCompletedVal.setText(String.valueOf(node.getTotalCompleted()));
            inspectorDroppedVal.setText(String.valueOf(node.getTotalDropped()));
            inspectorLoadBar.setProgress(node.getCurrentLoadPercent() / 100.0);
        }
    }

    private void updateLinkInspector(Link link) {
        inspectorTitle.setText("CABLE LINK INSPECTOR");
        inspectorIdVal.setText(link.source.getName() + " <-> " + link.target.getName());
        inspectorNameVal.setText(String.format("%.0f Gbps Optical Link", link.bandwidthGbps));
        inspectorTypeVal.setText("10/40/100G Fiber Channel");
        inspectorRegionVal.setText(link.source.getLocation().name() + " to " + link.target.getLocation().name());
        inspectorIpVal.setText(link.isUp ? "STATE: UP (Normal)" : "STATE: DOWN (Severed)");
        inspectorCoresVal.setText("Bandwidth: " + (int) link.bandwidthGbps + " Gbps");
        inspectorClockVal.setText("Haversine Delay: " + String.format("%.2f ms", link.latencyMs));
        inspectorRamVal.setText("Loss Rate: " + String.format("%.1f%%", link.packetLossPercent));
        inspectorQueueVal.setText("Packets Routed: " + link.packetsRouted);
        inspectorStatusVal.setText(link.isUp ? "ONLINE" : "OFFLINE");
        inspectorCompletedVal.setText(String.valueOf(link.packetsRouted));
        inspectorDroppedVal.setText(link.isUp ? "0" : "ALL");
        inspectorLoadBar.setProgress(link.isUp ? 0.35 : 0.0);

        btnConfigureSelected.setDisable(false);
        btnStartNode.setDisable(true);
        btnDrainNode.setDisable(true);
        btnStopNode.setDisable(true);
        btnDeleteSelected.setDisable(false);
    }

    /**
     * Node Configuration Dialog for real hardware specs editing.
     */
    /**
     * Node Configuration Dialog for real hardware specs editing, tailored to node type.
     */
    public void openNodeConfigurationDialog(TopologyNode node) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Configure " + node.getType() + ": " + node.getName() + " (" + node.getId() + ")");
        dialog.setHeaderText("Hardware Configuration & Network Placement");
        if (getScene() != null && getScene().getWindow() != null) {
            dialog.initOwner(getScene().getWindow());
        }

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(16));
        grid.setStyle("-fx-background-color: #ffffff;");

        TextField tfName = new TextField(node.getName());
        ComboBox<Location> cbLocation = new ComboBox<>();
        cbLocation.getItems().addAll(Location.values());
        cbLocation.setValue(node.getLocation());

        TextField tfIp = new TextField(node.getIpAddress());
        TextField tfPort = new TextField(String.valueOf(node.getPort()));

        Spinner<Integer> spCores = new Spinner<>(1, 256, Math.max(1, node.getCores()));
        TextField tfClock = new TextField(String.valueOf(node.getClockSpeedMhz()));
        TextField tfRam = new TextField(String.valueOf(node.getRamGb()));
        TextField tfQueue = new TextField(String.valueOf(node.getQueueLimit()));

        ComboBox<String> cbStatus = new ComboBox<>();
        cbStatus.getItems().addAll("ACTIVE", "DRAINING", "OFFLINE");
        cbStatus.setValue(node.getStatus());

        TextField tfClientRate = new TextField(String.format("%.0f", node.getClientRateRps()));
        TextField tfClientRam = new TextField(String.format("%.0f", node.getRequestRamMb()));
        TextField tfClientComplexity = new TextField(String.format("%.0f", node.getRequestComplexity()));
        ComboBox<String> cbWorkloadPreset = new ComboBox<>();
        cbWorkloadPreset.getItems().addAll(
                "Standard Web Application (128 MB RAM, 100 cycles)",
                "Lightweight Microservice (32 MB RAM, 30 cycles)",
                "Heavy Compute Batch (1,024 MB RAM, 500 cycles)",
                "Heavy AI / LLM Inference (8,192 MB RAM, 2,500 cycles)",
                "Custom Workload"
        );
        cbWorkloadPreset.setValue(node.getWorkloadType());

        cbWorkloadPreset.setOnAction(ev -> {
            String val = cbWorkloadPreset.getValue();
            if (val != null) {
                if (val.contains("Microservice")) {
                    tfClientRam.setText("32");
                    tfClientComplexity.setText("30");
                } else if (val.contains("Heavy Compute Batch")) {
                    tfClientRam.setText("1024");
                    tfClientComplexity.setText("500");
                } else if (val.contains("Heavy AI")) {
                    tfClientRam.setText("8192");
                    tfClientComplexity.setText("2500");
                } else if (val.contains("Standard Web")) {
                    tfClientRam.setText("128");
                    tfClientComplexity.setText("100");
                }
            }
        });

        if (node.getType() == TopologyNode.NodeType.CLIENT) {
            dialog.setHeaderText("Client Host Traffic Generator & Workload Profile");
            grid.add(new Label("Client Host Name:"), 0, 0);
            grid.add(tfName, 1, 0);
            grid.add(new Label("Geographic Origin (WAN Region):"), 0, 1);
            grid.add(cbLocation, 1, 1);

            grid.add(new Label("Traffic Egress Rate (req/s):"), 0, 2);
            HBox ratePresetBox = new HBox(4);
            ratePresetBox.setAlignment(Pos.CENTER_LEFT);
            String[] rLabels = {"50 r/s", "100 r/s", "250 r/s", "500 r/s", "1,000 r/s", "2,500 r/s"};
            String[] rVals = {"50", "100", "250", "500", "1000", "2500"};
            for (int i = 0; i < rLabels.length; i++) {
                final String v = rVals[i];
                Button b = new Button(rLabels[i]);
                b.getStyleClass().add("preset-pill");
                b.setOnAction(ev -> tfClientRate.setText(v));
                ratePresetBox.getChildren().add(b);
            }
            VBox rateVBox = new VBox(3, tfClientRate, ratePresetBox);
            grid.add(rateVBox, 1, 2);

            grid.add(new Label("Workload Profile Preset:"), 0, 3);
            grid.add(cbWorkloadPreset, 1, 3);

            grid.add(new Label("Request RAM Footprint (MB):"), 0, 4);
            grid.add(tfClientRam, 1, 4);

            grid.add(new Label("Request Compute Complexity:"), 0, 5);
            grid.add(tfClientComplexity, 1, 5);

            grid.add(new Label("Operational State:"), 0, 6);
            cbStatus.getItems().setAll("ACTIVE", "OFFLINE");
            cbStatus.setValue(node.getStatus());
            grid.add(cbStatus, 1, 6);

            grid.add(new Label("Public WAN IP Address:"), 0, 7);
            grid.add(tfIp, 1, 7);
            grid.add(new Label("Client Source Port:"), 0, 8);
            grid.add(tfPort, 1, 8);
        } else if (node.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
            dialog.setHeaderText("Hardware Load Balancer Appliance Specifications");
            grid.add(new Label("Appliance Name:"), 0, 0);
            grid.add(tfName, 1, 0);
            grid.add(new Label("Datacenter Placement:"), 0, 1);
            grid.add(cbLocation, 1, 1);
            grid.add(new Label("Virtual IP (VIP):"), 0, 2);
            grid.add(tfIp, 1, 2);
            grid.add(new Label("Listening Port:"), 0, 3);
            grid.add(tfPort, 1, 3);
            grid.add(new Label("ASIC Packet Cores:"), 0, 4);
            grid.add(spCores, 1, 4);
            grid.add(new Label("ASIC Clock (MHz):"), 0, 5);
            grid.add(tfClock, 1, 5);
            grid.add(new Label("ECC RAM Buffer (GB):"), 0, 6);
            grid.add(tfRam, 1, 6);
            grid.add(new Label("L4/L7 Ingress Queue Limit:"), 0, 7);
            grid.add(tfQueue, 1, 7);
        } else if (node.getType() == TopologyNode.NodeType.CLOUD_REGION) {
            dialog.setHeaderText("Cloud Gateway Router Settings");
            grid.add(new Label("Gateway Name:"), 0, 0);
            grid.add(tfName, 1, 0);
            grid.add(new Label("Cloud Region:"), 0, 1);
            grid.add(cbLocation, 1, 1);
            grid.add(new Label("Gateway VIP:"), 0, 2);
            grid.add(tfIp, 1, 2);
            grid.add(new Label("Routing Port:"), 0, 3);
            grid.add(tfPort, 1, 3);
        } else {
            // Compute Server
            dialog.setHeaderText("Backend Real Server Hardware Configuration");
            ComboBox<String> cbPreset = new ComboBox<>();
            cbPreset.getItems().addAll(
                    "Custom",
                    "General Purpose (8 vCPU, 32GB RAM, 3.2 GHz)",
                    "AWS c6i.4xlarge [Compute] (16 vCPU, 32GB RAM, 3.5 GHz)",
                    "AWS c7g.8xlarge [Compute] (32 vCPU, 64GB RAM, 3.0 GHz)",
                    "AWS m6i.4xlarge [Balanced] (16 vCPU, 64GB RAM, 3.5 GHz)",
                    "AWS r6i.8xlarge [High-Memory] (32 vCPU, 256GB RAM, 3.5 GHz)",
                    "Edge Blade (4 vCPU, 16GB RAM, 2.8 GHz)"
            );
            cbPreset.setValue("Custom");

            cbPreset.setOnAction(e -> {
                String val = cbPreset.getValue();
                if (val.contains("General")) {
                    spCores.getValueFactory().setValue(8);
                    tfClock.setText("3200");
                    tfRam.setText("32");
                    tfQueue.setText("1000");
                } else if (val.contains("c6i.4xlarge")) {
                    spCores.getValueFactory().setValue(16);
                    tfClock.setText("3500");
                    tfRam.setText("32");
                    tfQueue.setText("2000");
                } else if (val.contains("c7g.8xlarge")) {
                    spCores.getValueFactory().setValue(32);
                    tfClock.setText("3000");
                    tfRam.setText("64");
                    tfQueue.setText("5000");
                } else if (val.contains("m6i.4xlarge")) {
                    spCores.getValueFactory().setValue(16);
                    tfClock.setText("3500");
                    tfRam.setText("64");
                    tfQueue.setText("2500");
                } else if (val.contains("r6i.8xlarge")) {
                    spCores.getValueFactory().setValue(32);
                    tfClock.setText("3500");
                    tfRam.setText("256");
                    tfQueue.setText("8000");
                } else if (val.contains("Edge Blade")) {
                    spCores.getValueFactory().setValue(4);
                    tfClock.setText("2800");
                    tfRam.setText("16");
                    tfQueue.setText("500");
                }
            });

            grid.add(new Label("Server Node Name:"), 0, 0);
            grid.add(tfName, 1, 0);
            grid.add(new Label("Hardware Preset:"), 0, 1);
            grid.add(cbPreset, 1, 1);
            grid.add(new Label("Geographic Location:"), 0, 2);
            grid.add(cbLocation, 1, 2);
            grid.add(new Label("vCPU Cores:"), 0, 3);
            grid.add(spCores, 1, 3);
            grid.add(new Label("Clock Speed (MHz):"), 0, 4);
            grid.add(tfClock, 1, 4);
            grid.add(new Label("RAM Capacity (GB):"), 0, 5);
            grid.add(tfRam, 1, 5);
            grid.add(new Label("Listen Queue Limit:"), 0, 6);
            grid.add(tfQueue, 1, 6);
            grid.add(new Label("Private Service IP:"), 0, 7);
            grid.add(tfIp, 1, 7);
            grid.add(new Label("Service Port:"), 0, 8);
            grid.add(tfPort, 1, 8);
            grid.add(new Label("Operational State:"), 0, 9);
            grid.add(cbStatus, 1, 9);
        }

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            try {
                String newName = tfName.getText().trim();
                if (!newName.isEmpty()) node.setName(newName);

                node.setLocation(cbLocation.getValue());
                node.setIpAddress(tfIp.getText().trim());
                node.setPort(Integer.parseInt(tfPort.getText().trim()));

                if (node.getType() == TopologyNode.NodeType.SERVER || node.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                    node.setCores(spCores.getValue());
                    node.setClockSpeedMhz(Double.parseDouble(tfClock.getText().trim()));
                    node.setRamGb(Double.parseDouble(tfRam.getText().trim()));
                    node.setQueueLimit(Integer.parseInt(tfQueue.getText().trim()));
                }

                if (node.getType() == TopologyNode.NodeType.SERVER) {
                    node.setStatus(cbStatus.getValue());
                } else if (node.getType() == TopologyNode.NodeType.CLIENT) {
                    node.setClientRateRps(Double.parseDouble(tfClientRate.getText().trim()));
                    node.setRequestRamMb(Double.parseDouble(tfClientRam.getText().trim()));
                    node.setRequestComplexity(Double.parseDouble(tfClientComplexity.getText().trim()));
                    node.setWorkloadType(cbWorkloadPreset.getValue());
                    node.setStatus(cbStatus.getValue());
                    updateLiveThrottleLabel();
                }

                // Recalculate link latencies
                for (Link link : links) {
                    if (link.source == node || link.target == node) {
                        link.recalculateLatency();
                    }
                }

                autoSaveTopology();
                updateInspector(node);
                render();
                log("[CONFIG] Updated node " + node.getId() + " (" + node.getName() + ") - Type=" + node.getType() + ", IP=" + node.getIpAddress() + ", Loc=" + node.getLocation().name());
            } catch (Exception ex) {
                Alert err = new Alert(Alert.AlertType.ERROR, "Invalid configuration values: " + ex.getMessage());
                if (getScene() != null && getScene().getWindow() != null) err.initOwner(getScene().getWindow());
                err.show();
            }
        }
    }

    /**
     * Link Configuration Dialog for setting bandwidth, latency override, and failure state.
     */
    public void openLinkConfigurationDialog(Link link) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Configure Optical Cable Link");
        dialog.setHeaderText("Link between " + link.source.getName() + " and " + link.target.getName());

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(16));
        grid.setStyle("-fx-background-color: #ffffff;");

        ComboBox<Double> cbBw = new ComboBox<>();
        cbBw.getItems().addAll(1.0, 10.0, 25.0, 40.0, 100.0);
        cbBw.setValue(link.bandwidthGbps);

        TextField tfLatency = new TextField(link.latencyOverrideMs >= 0 ? String.valueOf(link.latencyOverrideMs) : "-1");
        TextField tfLoss = new TextField(String.valueOf(link.packetLossPercent));
        CheckBox cbState = new CheckBox("Link Interface UP (Enable Traffic)");
        cbState.setSelected(link.isUp);

        grid.add(new Label("Bandwidth (Gbps):"), 0, 0);
        grid.add(cbBw, 1, 0);

        grid.add(new Label("Latency Override (ms, -1 for Haversine):"), 0, 1);
        grid.add(tfLatency, 1, 1);

        grid.add(new Label("Packet Loss Rate (%):"), 0, 2);
        grid.add(tfLoss, 1, 2);

        grid.add(new Label("Operational State:"), 0, 3);
        grid.add(cbState, 1, 3);

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Optional<ButtonType> res = dialog.showAndWait();
        if (res.isPresent() && res.get() == ButtonType.OK) {
            try {
                link.bandwidthGbps = cbBw.getValue();
                link.latencyOverrideMs = Double.parseDouble(tfLatency.getText().trim());
                link.packetLossPercent = Double.parseDouble(tfLoss.getText().trim());
                link.isUp = cbState.isSelected();
                link.recalculateLatency();

                updateLinkInspector(link);
                render();
                log("[LINK CONFIG] Updated link between " + link.source.getName() + " and " + link.target.getName() + " (Speed: " + link.bandwidthGbps + "G, Latency: " + link.latencyMs + "ms, Up: " + link.isUp + ")");
            } catch (Exception ex) {
                new Alert(Alert.AlertType.ERROR, "Invalid link input: " + ex.getMessage()).showAndWait();
            }
        }
    }

    private void addServerNodePreset(String presetType) {
        int idx = nodes.size() + 1;
        String id = "srv-node-" + idx;
        int cores = 8;
        double clock = 3200.0;
        double ram = 32.0;
        int queue = 1000;
        Location loc = Location.MUMBAI;

        if ("Compute".equalsIgnoreCase(presetType)) {
            cores = 32;
            clock = 3500.0;
            ram = 64.0;
            queue = 4000;
            loc = Location.FRANKFURT;
        } else if ("Memory".equalsIgnoreCase(presetType)) {
            cores = 16;
            clock = 3200.0;
            ram = 128.0;
            queue = 5000;
            loc = Location.SINGAPORE;
        }

        TopologyNode node = new TopologyNode(id, "Server-" + idx + "-" + presetType, TopologyNode.NodeType.SERVER, 560, 160 + (nodes.size() * 35) % 400, loc, cores, clock, ram, queue);
        nodes.add(node);

        // Auto-connect to load balancer
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                links.add(new Link(n, node, 10.0));
                break;
            }
        }

        autoSaveNodeToDb(node);
        selectedNode = node;
        selectedLink = null;
        updateInspector(selectedNode);
        render();
        log("[TOPOLOGY] Added new Server Node: " + node.getName() + " (" + node.getId() + ")");
    }

    private void addClientNode() {
        int idx = nodes.size() + 1;
        TopologyNode client = new TopologyNode("client-" + idx, "Client Host " + idx, TopologyNode.NodeType.CLIENT, 80, 240 + (idx % 6) * 45, Location.MUMBAI, 0, 0, 0, 0);
        client.setClientRateRps(250.0);
        nodes.add(client);
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                links.add(new Link(client, n, 40.0));
                break;
            }
        }
        selectedNode = client;
        selectedLink = null;
        updateInspector(selectedNode);
        updateLiveThrottleLabel();
        render();
        autoSaveTopology();
        log("[TOPOLOGY] Added Traffic Generator Client: " + client.getName() + " (250 req/s, MUMBAI)");
    }

    private void addLoadBalancerNode() {
        TopologyNode lb = new TopologyNode("lb-core-" + (nodes.size() + 1), "SDSim Load Balancer", TopologyNode.NodeType.LOAD_BALANCER, 280, 320, Location.MUMBAI, 16, 3500.0, 64.0, 10000);
        nodes.add(lb);
        selectedNode = lb;
        selectedLink = null;
        updateInspector(selectedNode);
        render();
        log("[TOPOLOGY] Added SDSim Load Balancer Appliance.");
    }

    private void addCloudRegionNode() {
        TopologyNode cloud = new TopologyNode("gw-" + (nodes.size() + 1), "EU-Gateway", TopologyNode.NodeType.CLOUD_REGION, 420, 200, Location.FRANKFURT, 0, 0, 0, 0);
        nodes.add(cloud);
        selectedNode = cloud;
        selectedLink = null;
        updateInspector(selectedNode);
        render();
        log("[TOPOLOGY] Added Regional Cloud Gateway.");
    }

    private void autoSaveTopology() {
        try {
            topologyDao.saveTopologyTransaction(nodes, links);
            notifyFleetModified();
        } catch (SQLException ex) {
            log("[DB ERROR] Auto-save topology failed: " + ex.getMessage());
        }
    }

    private void deleteSelected() {
        if (selectedNode != null) {
            links.removeIf(l -> l.source == selectedNode || l.target == selectedNode);
            nodes.remove(selectedNode);
            autoSaveTopology();
            log("[TOPOLOGY] Removed node " + selectedNode.getName());
            selectedNode = null;
            updateInspector(null);
            render();
        } else if (selectedLink != null) {
            links.remove(selectedLink);
            autoSaveTopology();
            log("[TOPOLOGY] Removed link between " + selectedLink.source.getName() + " and " + selectedLink.target.getName());
            selectedLink = null;
            updateInspector(null);
            render();
        }
    }

    private void autoSaveNodeToDb(TopologyNode n) {
        autoSaveTopology();
    }

    private void setupMouseInteractions() {
        canvas.setFocusTraversable(true);
        canvas.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                if (isConnectingLink) {
                    isConnectingLink = false;
                    connectSourceNode = null;
                    btnCableTool.setSelected(false);
                    btnCableTool.setText("Cable Connect Tool");
                    canvas.setCursor(Cursor.DEFAULT);
                    render();
                    log("[CABLE TOOL] Cancelled cable connect mode.");
                }
                hideActiveContextMenu();
            }
        });

        canvas.setOnMouseMoved(e -> {
            currentMouseX = e.getX();
            currentMouseY = e.getY();
            if (isConnectingLink && connectSourceNode != null) {
                render();
            }
        });

        canvas.setOnMousePressed(e -> {
            canvas.requestFocus();
            hideActiveContextMenu();

            if (e.getButton() == MouseButton.SECONDARY) {
                handleRightClick(e);
                return;
            }

            draggedNode = null;
            TopologyNode clickedNode = findNodeAt(e.getX(), e.getY());

            if (isConnectingLink) {
                if (clickedNode != null) {
                    if (connectSourceNode == null) {
                        connectSourceNode = clickedNode;
                        btnCableTool.setText("Click Target Node...");
                        log("[CABLE TOOL] Selected source: " + clickedNode.getName());
                    } else if (connectSourceNode != clickedNode) {
                        // Create link
                        Link newLink = new Link(connectSourceNode, clickedNode, 10.0);
                        links.add(newLink);
                        log("[CABLE TOOL] Connected link: " + connectSourceNode.getName() + " <---> " + clickedNode.getName() + " (" + String.format("%.2f ms", newLink.latencyMs) + ")");
                        isConnectingLink = false;
                        btnCableTool.setSelected(false);
                        btnCableTool.setText("Cable Connect Tool");
                        canvas.setCursor(Cursor.DEFAULT);
                        connectSourceNode = null;
                        render();
                    }
                }
                return;
            }

            if (clickedNode != null) {
                selectedNode = clickedNode;
                selectedLink = null;
                draggedNode = clickedNode;
                dragOffsetX = e.getX() - clickedNode.getX();
                dragOffsetY = e.getY() - clickedNode.getY();
                updateInspector(selectedNode);

                if (e.getClickCount() == 2) {
                    openNodeConfigurationDialog(clickedNode);
                }
            } else {
                // Check if user clicked a link
                Link clickedLink = null;
                for (Link link : links) {
                    if (link.containsPoint(e.getX(), e.getY())) {
                        clickedLink = link;
                        break;
                    }
                }

                if (clickedLink != null) {
                    selectedLink = clickedLink;
                    selectedNode = null;
                    updateLinkInspector(selectedLink);

                    if (e.getClickCount() == 2) {
                        openLinkConfigurationDialog(clickedLink);
                    }
                } else {
                    selectedNode = null;
                    selectedLink = null;
                    updateInspector(null);
                }
            }
            render();
        });

        canvas.setOnMouseDragged(e -> {
            if (draggedNode != null && !isConnectingLink) {
                draggedNode.setX(Math.max(40, Math.min(canvas.getWidth() - 40, e.getX() - dragOffsetX)));
                draggedNode.setY(Math.max(40, Math.min(canvas.getHeight() - 40, e.getY() - dragOffsetY)));
                render();
            }
        });

        canvas.setOnMouseReleased(e -> draggedNode = null);
    }

    private void handleRightClick(javafx.scene.input.MouseEvent e) {
        hideActiveContextMenu();
        double x = e.getX();
        double y = e.getY();
        TopologyNode targetNode = findNodeAt(x, y);
        if (targetNode != null) {
            selectedNode = targetNode;
            selectedLink = null;
            updateInspector(selectedNode);
            render();

            ContextMenu menu = new ContextMenu();
            MenuItem itemConfig = new MenuItem("Configure Node...");
            itemConfig.setOnAction(ev -> openNodeConfigurationDialog(targetNode));

            MenuItem itemActive = new MenuItem("Start Node (ACTIVE)");
            itemActive.setOnAction(ev -> {
                targetNode.setStatus("ACTIVE");
                updateInspector(targetNode);
                render();
                autoSaveNodeToDb(targetNode);
            });

            MenuItem itemDrain = new MenuItem("Drain Node (DRAINING)");
            itemDrain.setOnAction(ev -> {
                targetNode.setStatus("DRAINING");
                updateInspector(targetNode);
                render();
                autoSaveNodeToDb(targetNode);
            });

            MenuItem itemStop = new MenuItem("Stop Node (OFFLINE)");
            itemStop.setOnAction(ev -> {
                targetNode.setStatus("OFFLINE");
                updateInspector(targetNode);
                render();
                autoSaveNodeToDb(targetNode);
            });

            MenuItem itemDuplicate = new MenuItem("Duplicate Node");
            itemDuplicate.setOnAction(ev -> {
                String newId = "node-" + UUID.randomUUID().toString().substring(0, 5);
                TopologyNode clone = targetNode.cloneWithOffset(40, 40, newId, targetNode.getName() + "-Copy");
                nodes.add(clone);
                for (TopologyNode lb : nodes) {
                    if (lb.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                        links.add(new Link(lb, clone, 10.0));
                        break;
                    }
                }
                autoSaveNodeToDb(clone);
                selectedNode = clone;
                updateInspector(selectedNode);
                render();
                log("[TOPOLOGY] Duplicated node: " + clone.getName());
            });

            MenuItem itemDel = new MenuItem("Delete Node");
            itemDel.setOnAction(ev -> deleteSelected());

            menu.getItems().addAll(itemConfig, new SeparatorMenuItem(), itemActive, itemDrain, itemStop, new SeparatorMenuItem(), itemDuplicate, itemDel);
            showContextMenu(menu, e.getScreenX(), e.getScreenY());
            return;
        }

        // Check if right-clicked on link
        for (Link link : links) {
            if (link.containsPoint(x, y)) {
                selectedLink = link;
                selectedNode = null;
                updateLinkInspector(link);
                render();

                ContextMenu linkMenu = new ContextMenu();
                MenuItem itemCfgLink = new MenuItem("Configure Link Properties...");
                itemCfgLink.setOnAction(ev -> openLinkConfigurationDialog(link));

                MenuItem itemToggle = new MenuItem(link.isUp ? "Sever Link (Set DOWN)" : "Restore Link (Set UP)");
                itemToggle.setOnAction(ev -> {
                    link.isUp = !link.isUp;
                    updateLinkInspector(link);
                    render();
                    log("[LINK] Link between " + link.source.getName() + " and " + link.target.getName() + " set to " + (link.isUp ? "UP" : "DOWN"));
                });

                MenuItem itemDelLink = new MenuItem("Delete Cable Link");
                itemDelLink.setOnAction(ev -> deleteSelected());

                linkMenu.getItems().addAll(itemCfgLink, itemToggle, new SeparatorMenuItem(), itemDelLink);
                showContextMenu(linkMenu, e.getScreenX(), e.getScreenY());
                return;
            }
        }

        // Right-clicked on empty canvas: Canvas Context Menu
        ContextMenu canvasMenu = new ContextMenu();
        MenuItem itemAddGen = new MenuItem("+ Add Compute Server (General)");
        itemAddGen.setOnAction(ev -> {
            TopologyNode node = new TopologyNode("srv-" + (nodes.size() + 1), "Server-" + (nodes.size() + 1), TopologyNode.NodeType.SERVER, x, y, Location.MUMBAI, 8, 3200.0, 32.0, 1000);
            nodes.add(node);
            autoSaveNodeToDb(node);
            selectedNode = node;
            updateInspector(node);
            render();
        });

        MenuItem itemAddLb = new MenuItem("+ Add Load Balancer Appliance");
        itemAddLb.setOnAction(ev -> {
            TopologyNode lb = new TopologyNode("lb-" + (nodes.size() + 1), "SDSim Load Balancer", TopologyNode.NodeType.LOAD_BALANCER, x, y, Location.MUMBAI, 16, 3500.0, 64.0, 10000);
            nodes.add(lb);
            selectedNode = lb;
            updateInspector(lb);
            render();
        });

        MenuItem itemAddClient = new MenuItem("+ Add Traffic Generator (Client)");
        itemAddClient.setOnAction(ev -> {
            int idx = nodes.size() + 1;
            TopologyNode cl = new TopologyNode("client-" + idx, "Client Host " + idx, TopologyNode.NodeType.CLIENT, x, y, Location.MUMBAI, 0, 0, 0, 0);
            cl.setClientRateRps(250.0);
            nodes.add(cl);
            for (TopologyNode n : nodes) {
                if (n.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                    links.add(new Link(cl, n, 40.0));
                    break;
                }
            }
            selectedNode = cl;
            selectedLink = null;
            updateInspector(cl);
            updateLiveThrottleLabel();
            render();
            autoSaveTopology();
            log("[TOPOLOGY] Added Traffic Generator Client: " + cl.getName() + " (250 req/s, MUMBAI)");
        });

        MenuItem itemCable = new MenuItem("Toggle Cable Connect Tool");
        itemCable.setOnAction(ev -> {
            btnCableTool.setSelected(!btnCableTool.isSelected());
            btnCableTool.fire();
        });

        MenuItem itemReset = new MenuItem("Reset to Default Topology");
        itemReset.setOnAction(ev -> initDefaultTopology());

        MenuItem itemClear = new MenuItem("Clear All Canvas");
        itemClear.setOnAction(ev -> clearTopology());

        canvasMenu.getItems().addAll(itemAddGen, itemAddLb, itemAddClient, new SeparatorMenuItem(), itemCable, new SeparatorMenuItem(), itemReset, itemClear);
        showContextMenu(canvasMenu, e.getScreenX(), e.getScreenY());
    }

    private TopologyNode findNodeAt(double x, double y) {
        for (int i = nodes.size() - 1; i >= 0; i--) {
            TopologyNode n = nodes.get(i);
            if (n.contains(x, y, 42)) {
                return n;
            }
        }
        return null;
    }

    /**
     * LIVE CONTINUOUS SIMULATION ENGINE.
     * Generates traffic dynamically over time, dispatching through the chosen algorithm.
     */
    private void setupLiveSimulationTimer() {
        liveTimer = new AnimationTimer() {
            private long lastNano = 0;

            @Override
            public void handle(long now) {
                if (lastNano == 0) {
                    lastNano = now;
                    return;
                }

                double dt = (now - lastNano) / 1_000_000_000.0;
                lastNano = now;
                if (dt > 0.1) dt = 0.1;

                if (isLiveRunning) {
                    dispatchLiveSimulationStep(dt);

                    // Continuous server CPU execution and queue drain
                    double avgClientComplexity = getLiveAvgComplexity();
                    double avgClientRam = getLiveAvgRam();

                    for (TopologyNode srv : nodes) {
                        if (srv.getType() == TopologyNode.NodeType.SERVER && "ACTIVE".equalsIgnoreCase(srv.getStatus())) {
                            // Max requests processed per second = (cores * clockSpeedMhz) / complexity
                            double drainRate = liveDrainRate(srv, avgClientComplexity);
                            double acc = serverWorkAccumulators.getOrDefault(srv.getId(), 0.0) + drainRate * dt;
                            int completed = (int) acc;
                            int drained = 0;
                            if (completed > 0) {
                                drained = Math.min(srv.getCurrentQueueDepth(), completed);
                                srv.setCurrentQueueDepth(srv.getCurrentQueueDepth() - drained);
                                srv.setTotalCompleted(srv.getTotalCompleted() + drained);
                                liveTotalCompleted += drained;
                                windowCompleted += drained;
                                windowCompletedByServer.merge(srv.getId(), drained, Integer::sum);
                                acc -= completed;
                            }
                            serverWorkAccumulators.put(srv.getId(), acc);

                            // Calculate instantaneous hardware load percent
                            double throughputLoad = Math.min(100.0, (drained / Math.max(0.001, drainRate * dt)) * 100.0);
                            double coreLoad = Math.min(100.0, ((double) srv.getCurrentQueueDepth() / Math.max(1, srv.getCores())) * 100.0);
                            double ramUsedMb = srv.getCurrentQueueDepth() * avgClientRam;
                            double ramLoad = Math.min(100.0, (ramUsedMb / (srv.getRamGb() * 1024.0)) * 100.0);
                            double targetLoad = Math.max(throughputLoad, Math.max(coreLoad, ramLoad));
                            if (srv.getCurrentQueueDepth() == 0 && drained == 0) {
                                targetLoad = 0.0;
                            }
                            double current = srv.getCurrentLoadPercent();
                            srv.setCurrentLoadPercent(current * 0.88 + targetLoad * 0.12);
                        }
                    }

                    // Periodically construct and emit LiveTelemetrySnapshot (every ~250ms)
                    if (now - lastSnapshotNano >= 250_000_000L) {
                        double windowSec = lastSnapshotNano == 0 ? 0.25 : (now - lastSnapshotNano) / 1_000_000_000.0;
                        lastSnapshotNano = now;
                        double liveIngressRps = windowDispatched / Math.max(0.05, windowSec);
                        double liveThroughputRps = windowCompleted / Math.max(0.05, windowSec);
                        double liveDropRps = windowDropped / Math.max(0.05, windowSec);
                        windowDispatched = 0;
                        windowCompleted = 0;
                        windowDropped = 0;

                        List<LiveTelemetrySnapshot.ServerHealth> serverHealthList = new ArrayList<>();
                        List<Double> observedLatencies = new ArrayList<>();
                        List<Integer> latencyWeights = new ArrayList<>();
                        double totalCpuSum = 0.0;
                        int activeServerCount = 0;
                        int totalServerCount = 0;

                        for (TopologyNode n : nodes) {
                            if (n.getType() == TopologyNode.NodeType.SERVER) {
                                totalServerCount++;
                                boolean isActive = "ACTIVE".equalsIgnoreCase(n.getStatus());
                                if (isActive) activeServerCount++;

                                double cpu = n.getCurrentLoadPercent();
                                totalCpuSum += cpu;
                                int qDepth = n.getCurrentQueueDepth();
                                int qLimit = n.getQueueLimit();
                                double ramUsed = qDepth * avgClientRam;

                                String health;
                                if (!isActive) {
                                    health = "DRAINING".equalsIgnoreCase(n.getStatus()) ? "DRAINING" : "OFFLINE";
                                } else if (qDepth >= qLimit * 0.9 || ramUsed >= (n.getRamGb() * 1024.0 * 0.95)) {
                                    health = "CRITICAL";
                                } else if (qDepth >= qLimit * 0.5 || cpu >= 80.0) {
                                    health = "STRESSED";
                                } else {
                                    health = "HEALTHY";
                                }

                                // Estimated request latency at this server: client RTT + queue wait + compute
                                double drainRate = liveDrainRate(n, avgClientComplexity);
                                double waitMs = drainRate > 0 ? (qDepth / drainRate) * 1000.0 : 0.0;
                                double computeMs = (avgClientComplexity / n.getClockSpeedMhz()) * 1000.0;
                                double netMs = liveAvgClientRttMs(n);
                                double latMs = netMs + waitMs + computeMs;
                                if (isActive) {
                                    observedLatencies.add(latMs);
                                    latencyWeights.add(windowCompletedByServer.getOrDefault(n.getId(), 0));
                                }

                                double srvTemp = 26.0 + (cpu * 0.40) + (qDepth * 0.04);

                                serverHealthList.add(new LiveTelemetrySnapshot.ServerHealth(
                                        n.getId(), n.getName(), n.getLocation() != null ? n.getLocation().name() : "MUMBAI",
                                        n.getCores(), n.getRamGb(), cpu, qDepth, qLimit, ramUsed,
                                        n.getTotalCompleted(), n.getTotalDropped(),
                                        n.getStatus(), health, srvTemp
                                ));
                            }
                        }

                        // Percentiles over requests: each server's estimate is weighted by the requests it completed this window
                        double p50 = weightedPercentile(observedLatencies, latencyWeights, 0.50);
                        double p90 = weightedPercentile(observedLatencies, latencyWeights, 0.90);
                        double p99 = weightedPercentile(observedLatencies, latencyWeights, 0.99);
                        windowCompletedByServer.clear();

                        double avgCpu = totalServerCount > 0 ? totalCpuSum / totalServerCount : 0.0;
                        double chassisTemp = 28.0 + (avgCpu * 0.38) + (liveTotalDropped > 0 ? 3.0 : 0.0);
                        int fanRpm = 3200 + (int) (avgCpu * 38.0);

                        double dropRate = liveTotalDispatched > 0 ? ((double) liveTotalDropped / liveTotalDispatched) * 100.0 : 0.0;
                        lblLiveMetrics.setText(String.format(
                                "● LIVE (fluid estimate): Ingress: %,.0f r/s | Throughput: %,.0f r/s | Latency: %.1f ms (P99: %.1f ms) | Drops: %,d (%.1f%%) | Fleet: %d active",
                                liveIngressRps, liveThroughputRps, p50, p99, liveTotalDropped, dropRate, activeServerCount
                        ));

                        if (onLiveTelemetry != null) {
                            LiveTelemetrySnapshot snapshot = new LiveTelemetrySnapshot(
                                    System.currentTimeMillis(),
                                    (now - liveStartNano) / 1_000_000_000.0,
                                    algoSelector.getValue(),
                                    liveIngressRps, liveThroughputRps, liveDropRps,
                                    liveTotalDispatched, liveTotalCompleted, liveTotalDropped,
                                    p50, p90, p99, avgCpu, chassisTemp, fanRpm,
                                    activeServerCount, totalServerCount, serverHealthList
                            );
                            onLiveTelemetry.accept(snapshot);
                        }
                    }
                }

                // Update animated packets safely without ConcurrentModificationException
                if (!packets.isEmpty()) {
                    List<AnimatedPacket> returnPackets = new ArrayList<>();
                    packets.removeIf(p -> {
                        p.progress += p.speed;
                        if (p.progress >= 1.0) {
                            if (!p.isReturnPacket && !p.isDropped) {
                                p.link.packetsRouted++;
                                // Schedule return packet safely
                                returnPackets.add(new AnimatedPacket(p.link, 0.05, true, false));
                            } else if (p.isDropped) {
                                p.link.packetsRouted++;
                            }
                            return true;
                        }
                        return false;
                    });
                    if (!returnPackets.isEmpty() && packets.size() < 120) {
                        packets.addAll(returnPackets);
                    }
                    render();
                }
            }
        };
        liveTimer.start();
    }

    public double getActiveClientsAggregateRate() {
        double sum = 0.0;
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.CLIENT && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                sum += n.getClientRateRps();
            }
        }
        return sum;
    }

    /**
     * Requests per second a server can drain, using the same SMT-aware CPU model as the DES engine
     * (Specs.standard: physical cores = vCPUs / 2, gamma = 1.30).
     */
    private static double liveDrainRate(TopologyNode n, double avgComplexity) {
        if (n.getCores() <= 0 || n.getClockSpeedMhz() <= 0) return 0.0;
        double effectiveCores = new CPU(n.getClockSpeedMhz(), n.getCores()).getEffectiveCoreCapacity();
        return (effectiveCores * n.getClockSpeedMhz()) / Math.max(10.0, avgComplexity);
    }

    /** Mean calibrated round-trip time (ms) from the active clients to this server. */
    private double liveAvgClientRttMs(TopologyNode server) {
        double sum = 0.0;
        int count = 0;
        for (TopologyNode c : nodes) {
            if (c.getType() == TopologyNode.NodeType.CLIENT && "ACTIVE".equalsIgnoreCase(c.getStatus())) {
                sum += c.getLocation().calibratedRttSeconds(server.getLocation()) * 1000.0;
                count++;
            }
        }
        return count > 0 ? sum / count : 0.0;
    }

    /** Nearest-rank percentile with integer weights; falls back to equal weights when none are positive. */
    private static double weightedPercentile(List<Double> values, List<Integer> weights, double p) {
        if (values.isEmpty()) return 0.0;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(values::get));
        long total = 0;
        for (int w : weights) total += Math.max(0, w);
        boolean unweighted = total == 0;
        if (unweighted) total = values.size();
        double target = Math.ceil(p * total);
        long cum = 0;
        for (int idx : order) {
            cum += unweighted ? 1 : Math.max(0, weights.get(idx));
            if (cum >= target) return values.get(idx);
        }
        return values.get(order.get(order.size() - 1));
    }

    public double getLiveAvgComplexity() {
        double sumComp = 0.0;
        double sumRates = 0.0;
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.CLIENT && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                double r = n.getClientRateRps();
                sumComp += n.getRequestComplexity() * r;
                sumRates += r;
            }
        }
        return sumRates > 0 ? (sumComp / sumRates) : 100.0;
    }

    public double getLiveAvgRam() {
        double sumRam = 0.0;
        double sumRates = 0.0;
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.CLIENT && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                double r = n.getClientRateRps();
                sumRam += n.getRequestRamMb() * r;
                sumRates += r;
            }
        }
        return sumRates > 0 ? (sumRam / sumRates) : 128.0;
    }

    private void updateLiveThrottleLabel() {
        double agg = getActiveClientsAggregateRate();
        double throttle = sliderLiveRate.getValue() / 100.0;
        lblLiveRate.setText(String.format("%.0f%% (Agg: %,.0f r/s)", sliderLiveRate.getValue(), agg * throttle));
    }

    private void toggleLiveSimulation() {
        isLiveRunning = btnLivePlayPause.isSelected();
        if (isLiveRunning) {
            btnLivePlayPause.setText("Pause Live");
            btnLivePlayPause.setStyle("-fx-background-color: #d97706;");
            liveStartNano = System.nanoTime();
            lastSnapshotNano = System.nanoTime();
            windowDispatched = 0;
            windowCompleted = 0;
            windowCompletedByServer.clear();
            windowDropped = 0;
            log("[LIVE ENGINE] Live traffic stream started. Aggregate egress capacity: " + String.format("%.0f", getActiveClientsAggregateRate()) + " req/s.");
        } else {
            btnLivePlayPause.setText("Resume Live");
            btnLivePlayPause.setStyle("-fx-background-color: #28a745;");
            log("[LIVE ENGINE] Live traffic stream paused.");
        }
    }

    private void stopLiveSimulation() {
        isLiveRunning = false;
        btnLivePlayPause.setSelected(false);
        btnLivePlayPause.setText("Play Live");
        btnLivePlayPause.setStyle("-fx-background-color: #28a745;");
        packets.clear();
        clientAccumulators.clear();
        serverWorkAccumulators.clear();
        liveStartNano = 0;
        lastSnapshotNano = 0;
        windowDispatched = 0;
        windowCompleted = 0;
        windowCompletedByServer.clear();
        windowDropped = 0;
        for (TopologyNode n : nodes) {
            n.setCurrentLoadPercent(0.0);
            n.setCurrentQueueDepth(0);
        }
        lblLiveMetrics.setText("LIVE TRAFFIC: STOPPED / IDLE");
        if (liveAlgo != null) {
            liveAlgo.reset();
            liveAlgo = null;
        }
        lastSelectedAlgoName = null;
        render();
        if (onLiveStopped != null) {
            onLiveStopped.run();
        }
        log("[LIVE ENGINE] Live traffic stream stopped and reset.");
    }

    private void dispatchLiveSimulationStep(double dt) {
        TopologyNode lbNode = null;
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.LOAD_BALANCER) {
                lbNode = n;
                break;
            }
        }

        if (lbNode == null) {
            lblLiveMetrics.setText(String.format("LIVE: %,d Dispatched | %,d Completed | %,d Drops [NO LOAD BALANCER]",
                    liveTotalDispatched, liveTotalCompleted, liveTotalDropped));
            return;
        }

        List<TopologyNode> activeClients = new ArrayList<>();
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.CLIENT && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                Link clLink = findLinkBetween(n, lbNode);
                if (clLink != null && clLink.isUp) {
                    activeClients.add(n);
                }
            }
        }

        if (activeClients.isEmpty()) {
            lblLiveMetrics.setText(String.format("LIVE: %,d Dispatched | %,d Completed | %,d Drops [NO ACTIVE CLIENTS]",
                    liveTotalDispatched, liveTotalCompleted, liveTotalDropped));
            return;
        }

        List<TopologyNode> activeConnectedServers = new ArrayList<>();
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.SERVER && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                Link serverLink = findLinkBetween(lbNode, n);
                if (serverLink != null && serverLink.isUp) {
                    activeConnectedServers.add(n);
                }
            }
        }

        double throttle = sliderLiveRate.getValue() / 100.0;

        if (activeConnectedServers.isEmpty()) {
            for (TopologyNode c : activeClients) {
                double acc = clientAccumulators.getOrDefault(c.getId(), 0.0) + c.getClientRateRps() * throttle * dt;
                int spawn = (int) acc;
                clientAccumulators.put(c.getId(), acc - spawn);
                if (spawn > 0) {
                    liveTotalDispatched += spawn;
                    liveTotalDropped += spawn;
                    windowDispatched += spawn;
                    windowDropped += spawn;
                    c.setTotalDropped(c.getTotalDropped() + spawn);
                }
            }
            lblLiveMetrics.setText(String.format("LIVE: %,d Dispatched | %,d Completed | %,d Drops [NO ACTIVE SERVERS]",
                    liveTotalDispatched, liveTotalCompleted, liveTotalDropped));
            return;
        }

        double avgLiveClientRam = getLiveAvgRam();
        List<Server> fleet = new ArrayList<>();
        Map<Integer, TopologyNode> sidMap = new HashMap<>();
        Server.resetIdCounter();
        for (TopologyNode sn : activeConnectedServers) {
            Server s = sn.toServer();
            int qDepth = sn.getCurrentQueueDepth();
            s.inFlightRequests = qDepth;
            for (int k = 0; k < qDepth; k++) {
                s.backlogQueue.add(new Request("dummy", new Work(sn.getRequestRamMb(), sn.getRequestComplexity()), Time.zero(), sn.getLocation()));
            }
            int activeCores = (int) Math.round((sn.getCurrentLoadPercent() / 100.0) * sn.getCores());
            for (int k = 0; k < activeCores; k++) {
                s.S.Cpu.acquireCore();
            }
            double usedRam = qDepth * avgLiveClientRam;
            s.S.Ram.allocate(Math.min(sn.getRamGb() * 1024.0, usedRam));
            s.available_ram = Math.max(0.0, (sn.getRamGb() * 1024.0) - usedRam);

            if (qDepth >= sn.getQueueLimit() || ((qDepth + 1) * avgLiveClientRam) > (sn.getRamGb() * 1024.0)) {
                while (s.backlogQueue.size() < s.queueLimit) {
                    s.backlogQueue.add(new Request("dummy", new Work(sn.getRequestRamMb(), sn.getRequestComplexity()), Time.zero(), sn.getLocation()));
                }
                s.status = "QUEUE_FULL";
            }

            fleet.add(s);
            sidMap.put(s.sid, sn);
        }

        LoadBalancingAlgorithm algo = getActiveLiveAlgorithm();

        for (TopologyNode c : activeClients) {
            Link clientLink = findLinkBetween(c, lbNode);
            double acc = clientAccumulators.getOrDefault(c.getId(), 0.0) + c.getClientRateRps() * throttle * dt;
            int spawn = (int) acc;
            clientAccumulators.put(c.getId(), acc - spawn);

            for (int i = 0; i < spawn; i++) {
                liveTotalDispatched++;
                windowDispatched++;
                Request dummyReq = new Request(c.getName() + "-" + liveTotalDispatched, new Work(c.getRequestRamMb(), c.getRequestComplexity()), new Time(0.0), c.getLocation());
                Server chosen = algo.selectServer(dummyReq, fleet, 0.0);

                if (chosen != null) {
                    TopologyNode targetNode = sidMap.get(chosen.sid);
                    if (targetNode != null) {
                        Link srvLink = findLinkBetween(lbNode, targetNode);
                        if (srvLink != null && srvLink.isUp) {
                            // Check Backlog Queue Limit (HTTP 503 Backlog Full)
                            boolean queueFull = targetNode.getCurrentQueueDepth() >= targetNode.getQueueLimit();
                            // Check Physical Server RAM capacity (HTTP 503 OOM Overload)
                            boolean ramOom = ((targetNode.getCurrentQueueDepth() + 1) * c.getRequestRamMb()) > (targetNode.getRamGb() * 1024.0);

                            if (queueFull || ramOom) {
                                liveTotalDropped++;
                                windowDropped++;
                                targetNode.setTotalDropped(targetNode.getTotalDropped() + 1);
                                c.setTotalDropped(c.getTotalDropped() + 1);
                                if (packets.size() < 120) {
                                    packets.add(new AnimatedPacket(clientLink, 0.045, false, false));
                                    packets.add(new AnimatedPacket(srvLink, 0.055, false, true)); // Red drop packet
                                }
                            } else {
                                targetNode.setCurrentQueueDepth(targetNode.getCurrentQueueDepth() + 1);
                                chosen.inFlightRequests++;
                                chosen.backlogQueue.add(dummyReq);
                                chosen.S.Ram.allocate(c.getRequestRamMb());
                                chosen.available_ram = Math.max(0.0, chosen.available_ram - c.getRequestRamMb());
                                if (targetNode.getCurrentQueueDepth() >= targetNode.getQueueLimit() ||
                                        ((targetNode.getCurrentQueueDepth() + 1) * c.getRequestRamMb()) > (targetNode.getRamGb() * 1024.0)) {
                                    while (chosen.backlogQueue.size() < chosen.queueLimit) {
                                        chosen.backlogQueue.add(dummyReq);
                                    }
                                    chosen.status = "QUEUE_FULL";
                                }
                                if (packets.size() < 120) {
                                    packets.add(new AnimatedPacket(clientLink, 0.045, false, false));
                                    packets.add(new AnimatedPacket(srvLink, 0.035 + liveRng.nextDouble() * 0.02, false, false));
                                }
                            }
                        } else {
                            liveTotalDropped++;
                            windowDropped++;
                            targetNode.setTotalDropped(targetNode.getTotalDropped() + 1);
                            c.setTotalDropped(c.getTotalDropped() + 1);
                        }
                    } else {
                        liveTotalDropped++;
                        windowDropped++;
                        c.setTotalDropped(c.getTotalDropped() + 1);
                    }
                } else {
                    liveTotalDropped++;
                    windowDropped++;
                    c.setTotalDropped(c.getTotalDropped() + 1);
                }
            }
        }

        double aggActive = 0.0;
        for (TopologyNode c : activeClients) aggActive += c.getClientRateRps() * throttle;
        double dropRate = liveTotalDispatched > 0 ? ((double) liveTotalDropped / liveTotalDispatched) * 100.0 : 0.0;
        lblLiveMetrics.setText(String.format("LIVE: %,.0f r/s (%d clients) | Dispatched: %,d | Completed: %,d | Drops: %,d (%.1f%%)",
                aggActive, activeClients.size(), liveTotalDispatched, liveTotalCompleted, liveTotalDropped, dropRate));
        if (selectedNode != null) updateInspector(selectedNode);
    }

    private Link findLinkBetween(TopologyNode a, TopologyNode b) {
        for (Link l : links) {
            if ((l.source == a && l.target == b) || (l.source == b && l.target == a)) {
                return l;
            }
        }
        return null;
    }

    private LoadBalancingAlgorithm getSelectedAlgorithm() {
        String algoName = algoSelector.getValue();
        if (algoName.contains("Peak EWMA")) {
            return new PeakEwmaP2CAlgorithm("P2C with Peak EWMA", 0.3, new Random(42));
        } else if (algoName.contains("HPX")) {
            return new HpxAdaptiveStealingAlgorithm("HPX Adaptive Work-Stealing", 2.0);
        } else if (algoName.contains("Predictive Latency")) {
            return new PredictiveLatencyGradientAlgorithm("Predictive Latency Gradient (PLGO)");
        } else if (algoName.contains("Least Connections")) {
            return new LeastConnectionsAlgorithm();
        } else if (algoName.contains("Weighted Round Robin")) {
            return new WeightedRoundRobinAlgorithm();
        } else {
            return new RoundRobinAlgorithm();
        }
    }

    /**
     * BATCH DISCRETE-EVENT SIMULATION KERNEL (Zero Mock Data).
     */
    private void runBatchSimulation() {
        if (isBatchSimulating) return;

        int reqCount;
        try {
            reqCount = Integer.parseInt(tfRequestCount.getText().trim());
            if (reqCount < 1 || reqCount > 1_000_000) {
                Alert warn = new Alert(Alert.AlertType.WARNING, "Requests must be between 1 and 1,000,000.");
                if (getScene() != null && getScene().getWindow() != null) {
                    warn.initOwner(getScene().getWindow());
                }
                warn.show();
                return;
            }
        } catch (NumberFormatException e) {
            Alert warn = new Alert(Alert.AlertType.WARNING, "Request count must be an integer (e.g. 100000).");
            if (getScene() != null && getScene().getWindow() != null) {
                warn.initOwner(getScene().getWindow());
            }
            warn.show();
            return;
        }

        TopologyNode lbNode = null;
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.LOAD_BALANCER && lbNode == null) lbNode = n;
        }

        if (lbNode == null) {
            Alert warn = new Alert(Alert.AlertType.WARNING, "Topology Validation Error: No SDSim Load Balancer appliance found on canvas! Please add a SDSim Load Balancer to route traffic.");
            if (getScene() != null && getScene().getWindow() != null) warn.initOwner(getScene().getWindow());
            warn.show();
            return;
        }

        List<TopologyNode> activeClients = new ArrayList<>();
        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.CLIENT && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                Link clLink = findLinkBetween(n, lbNode);
                if (clLink != null && clLink.isUp) {
                    activeClients.add(n);
                }
            }
        }

        if (activeClients.isEmpty()) {
            Alert warn = new Alert(Alert.AlertType.WARNING, "Topology Validation Error: No active Client Host connected to the Load Balancer! Ensure at least one Client Host is in ACTIVE state and has an active cable link to the Load Balancer.");
            if (getScene() != null && getScene().getWindow() != null) warn.initOwner(getScene().getWindow());
            warn.show();
            return;
        }

        List<Server> fleet = new ArrayList<>();
        Map<Integer, TopologyNode> sidToNodeMap = new HashMap<>();

        Server.resetIdCounter();
        Request.resetIdCounter();

        for (TopologyNode n : nodes) {
            if (n.getType() == TopologyNode.NodeType.SERVER && "ACTIVE".equalsIgnoreCase(n.getStatus())) {
                Link serverLink = findLinkBetween(lbNode, n);
                if (serverLink != null && serverLink.isUp) {
                    Server s = n.toServer();
                    fleet.add(s);
                    sidToNodeMap.put(s.sid, n);
                }
            }
        }

        if (fleet.isEmpty()) {
            Alert warn = new Alert(Alert.AlertType.WARNING, "Topology Validation Error: Load Balancer has NO reachable ACTIVE backend servers! Ensure servers are connected to the Load Balancer with active cables and their state is ACTIVE.");
            if (getScene() != null && getScene().getWindow() != null) {
                warn.initOwner(getScene().getWindow());
            }
            warn.show();
            return;
        }

        LoadBalancingAlgorithm algo = getSelectedAlgorithm();
        double totalClientRate = 0.0;
        for (TopologyNode c : activeClients) totalClientRate += c.getClientRateRps();
        if (totalClientRate <= 0.0) totalClientRate = activeClients.size() * 250.0;

        String profile = cbLoadProfile.getValue();
        double effectiveRate = totalClientRate;
        if (profile != null) {
            if (profile.contains("Canonical")) effectiveRate = 4000.0;
            else if (profile.contains("1,500")) effectiveRate = 1500.0;
            else if (profile.contains("3,000")) effectiveRate = 3000.0;
            else if (profile.contains("6,000")) effectiveRate = 6000.0;
            else if (profile.contains("Uncapped")) effectiveRate = 50000.0;
        }

        final double aggregateArrivalRate = effectiveRate;
        final List<TopologyNode> clientFleet = new ArrayList<>(activeClients);
        // Each client's share of traffic is proportional to its configured rate (uniform if none are set),
        // independent of any load-profile override of the aggregate rate.
        double configuredRateSum = 0.0;
        for (TopologyNode c : activeClients) configuredRateSum += Math.max(0.0, c.getClientRateRps());
        final double clientRateSum = configuredRateSum;
        final Map<String, int[]> clientTelemetry = new HashMap<>();

        isBatchSimulating = true;
        btnRunBatchSim.setDisable(true);
        simProgress.setProgress(ProgressIndicator.INDETERMINATE_PROGRESS);

        final int totalReqs = reqCount;

        Task<SimulationStats> task = new Task<>() {
            @Override
            protected SimulationStats call() throws Exception {
                Random rng = new Random(1337);
                ArrayList<Request> requests = new ArrayList<>(totalReqs);
                double clock = 0.0;
                boolean isCanonical = profile != null && profile.contains("Canonical");

                for (int i = 1; i <= totalReqs; i++) {
                    clock += (1.0 / aggregateArrivalRate);

                    // Proportional selection of source client based on rate
                    TopologyNode sourceClient = clientFleet.get(clientFleet.size() - 1);
                    if (clientRateSum <= 0.0) {
                        sourceClient = clientFleet.get(rng.nextInt(clientFleet.size()));
                    } else {
                        double r = rng.nextDouble() * clientRateSum;
                        double accum = 0.0;
                        for (TopologyNode cn : clientFleet) {
                            accum += Math.max(0.0, cn.getClientRateRps());
                            if (r < accum) {
                                sourceClient = cn;
                                break;
                            }
                        }
                    }

                    Work work;
                    if (isCanonical) {
                        work = WorkloadTrace.sampleWork(WorkloadTrace.CANONICAL_MEASURED_MIX, rng);
                    } else {
                        double ramVariance = 0.85 + rng.nextDouble() * 0.3;
                        double compVariance = 0.85 + rng.nextDouble() * 0.3;
                        double ram = sourceClient.getRequestRamMb() * ramVariance;
                        double complexity = sourceClient.getRequestComplexity() * compVariance;
                        work = new Work(ram, complexity);
                    }
                    requests.add(new Request(sourceClient.getName() + "-" + i, work, new Time(clock), sourceClient.getLocation()));
                }

                LoadBalancer lb = new LoadBalancer(new ArrayList<>(fleet), algo);
                lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
                Simulation sim = new Simulation(lb, requests, ReliabilityPolicy.standard());
                sim.setPrintReportOnEnd(false);
                sim.run();
                SimulationStats stats = sim.getStats();

                for (Request req : requests) {
                    // Retries are named "<client>-<n>-retry1"; strip the retry suffix before extracting the client
                    String q = req.query;
                    int retryIdx = q.indexOf("-retry");
                    if (retryIdx > 0) q = q.substring(0, retryIdx);
                    int lastDash = q.lastIndexOf('-');
                    String cName = lastDash > 0 ? q.substring(0, lastDash) : "";
                    int[] counts = clientTelemetry.computeIfAbsent(cName, k -> new int[2]);
                    if (req.status == RequestStatus.COMPLETED) {
                        counts[0]++;
                    } else {
                        counts[1]++;
                    }
                }

                // Persist run and request logs to SQLite
                String runId = "run-" + UUID.randomUUID().toString().substring(0, 8);
                BenchmarkRunEntity runEntity = BenchmarkRunEntity.fromStats(runId, algo.getName(), stats);
                List<RequestLogEntity> logs = new ArrayList<>();
                int targetSamples = Math.min(60, requests.size());
                double stride = (double) requests.size() / targetSamples;
                for (int i = 0; i < targetSamples; i++) {
                    int s = Math.min(requests.size() - 1, (int) (i * stride));
                    Request r = requests.get(s);
                    String srvName = (r.assignedServerId > 0 && r.assignedServerId <= fleet.size())
                            ? fleet.get(r.assignedServerId - 1).name : "node-" + r.assignedServerId;
                    logs.add(new RequestLogEntity(runId, r.query, srvName, r.getTotalLatency() * 1000.0, r.status.name(), 1024));
                }
                runDao.saveRunWithLogsTransaction(runEntity, logs);

                return stats;
            }
        };

        task.setOnSucceeded(e -> {
            isBatchSimulating = false;
            btnRunBatchSim.setDisable(false);
            simProgress.setProgress(1.0);

            SimulationStats stats = task.getValue();

            // Update nodes with actual measured core utilization and counts
            for (SimulationStats.ServerStat ss : stats.serverStats) {
                TopologyNode tn = sidToNodeMap.get(ss.sid);
                if (tn != null) {
                    tn.setCurrentLoadPercent(ss.utilizationPercent);
                    tn.setTotalCompleted(ss.completed);
                    tn.setTotalDropped(ss.droppedRam + ss.droppedQueue);
                }
            }

            // Update individual client completed and dropped counts
            for (TopologyNode cn : clientFleet) {
                int[] c = clientTelemetry.get(cn.getName());
                if (c != null) {
                    cn.setTotalCompleted(c[0]);
                    cn.setTotalDropped(c[1]);
                } else {
                    cn.setTotalCompleted(0);
                    cn.setTotalDropped(0);
                }
            }

            // Spawn animated packet burst
            packets.clear();
            for (Link link : links) {
                for (int p = 0; p < 4; p++) {
                    packets.add(new AnimatedPacket(link, 0.02 + p * 0.015, false, false));
                }
            }

            updateInspector(selectedNode);
            render();

            log(String.format("[DISCRETE ENGINE] Batch executed %s with %d requests: Completed=%d, Drops=%d, Throughput=%.1f r/s, P50=%.2f ms, P99=%.2f ms",
                    stats.algorithmName, stats.totalSubmitted, stats.totalCompleted,
                    stats.totalDroppedRam + stats.totalDroppedQueue + stats.totalDroppedTimeout,
                    stats.throughputReqPerSec, stats.p50Latency * 1000.0, stats.p99Latency * 1000.0));

            // Update Post-Simulation Results HUD bar
            lblHudMetrics.setText(String.format(
                    "Algo: %s | Reqs: %,d across %d clients (Agg: %,.0f r/s) | Completed: %,d (%.1f%%) | Drops: %,d | Throughput: %,.1f r/s | P50: %.2f ms | P99: %.2f ms",
                    stats.algorithmName, stats.totalSubmitted, clientFleet.size(), aggregateArrivalRate,
                    stats.totalCompleted,
                    (stats.totalCompleted * 100.0 / Math.max(1, stats.totalSubmitted)),
                    stats.totalDroppedRam + stats.totalDroppedQueue + stats.totalDroppedTimeout,
                    stats.throughputReqPerSec, stats.p50Latency * 1000.0, stats.p99Latency * 1000.0
            ));

            if (onSimulationCompleteCallback != null) {
                onSimulationCompleteCallback.accept(stats);
            }

            // Show real result modal
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Simulation Benchmark Completed");
            alert.setHeaderText("Kernel Run Result: " + stats.algorithmName);
            alert.setContentText(String.format(
                    "Throughput: %,.1f req/s\n" +
                    "Completed: %,d / %,d (%.2f%%)\n" +
                    "Total Drops: %,d\n" +
                    "P50 Median Latency: %.2f ms\n" +
                    "P90 Latency: %.2f ms\n" +
                    "P99 Tail Latency: %.2f ms\n" +
                    "Simulated Clock Time: %.2f s\n\n" +
                    "Telemetry successfully committed to SQLite database.",
                    stats.throughputReqPerSec, stats.totalCompleted, stats.totalSubmitted,
                    (stats.totalCompleted * 100.0 / stats.totalSubmitted),
                    stats.totalDroppedRam + stats.totalDroppedQueue + stats.totalDroppedTimeout,
                    stats.p50Latency * 1000.0, stats.p90Latency * 1000.0, stats.p99Latency * 1000.0,
                    stats.totalSimTimeSeconds
            ));
            if (getScene() != null && getScene().getWindow() != null) {
                alert.initOwner(getScene().getWindow());
            }
            alert.show();
        });

        task.setOnFailed(e -> {
            isBatchSimulating = false;
            btnRunBatchSim.setDisable(false);
            simProgress.setProgress(0.0);
            log("[ERROR] Simulation failed: " + task.getException().getMessage());
            Alert err = new Alert(Alert.AlertType.ERROR, "Simulation error: " + task.getException().getMessage());
            if (getScene() != null && getScene().getWindow() != null) {
                err.initOwner(getScene().getWindow());
            }
            err.show();
        });

        Thread th = new Thread(task);
        th.setDaemon(true);
        th.start();
    }

    public void syncTopologyToDatabase() {
        try {
            topologyDao.saveTopologyTransaction(nodes, links);
            topologyDao.saveConfig("selected_algo", algoSelector.getValue());
            topologyDao.saveConfig("request_count", tfRequestCount.getText().trim());
            notifyFleetModified();
            log("[DB] Full network topology (" + nodes.size() + " nodes, " + links.size() + " links) synced to SQLite.");
            Alert info = new Alert(Alert.AlertType.INFORMATION, "Full network topology (" + nodes.size() + " nodes, " + links.size() + " links) synchronized to SQLite database.");
            if (getScene() != null && getScene().getWindow() != null) {
                info.initOwner(getScene().getWindow());
            }
            info.show();
        } catch (SQLException ex) {
            Alert err = new Alert(Alert.AlertType.ERROR, "Database error: " + ex.getMessage());
            if (getScene() != null && getScene().getWindow() != null) {
                err.initOwner(getScene().getWindow());
            }
            err.show();
        }
    }

    public void syncFromDatabase() {
        try {
            List<TopologyNode> dbNodes = topologyDao.loadNodes();
            List<TopologyLinkEntity> dbLinks = topologyDao.loadLinks();

            if (dbNodes.isEmpty()) {
                log("[DB] No topology stored in SQLite database to load.");
                return;
            }

            nodes.clear();
            links.clear();
            packets.clear();

            nodes.addAll(dbNodes);
            Map<String, TopologyNode> nodeMap = new HashMap<>();
            for (TopologyNode n : nodes) {
                nodeMap.put(n.getId(), n);
            }

            for (TopologyLinkEntity le : dbLinks) {
                TopologyNode src = nodeMap.get(le.getSourceId());
                TopologyNode tgt = nodeMap.get(le.getTargetId());
                if (src != null && tgt != null) {
                    Link link = new Link(src, tgt, le.getBandwidthGbps());
                    link.latencyMs = le.getLatencyMs();
                    link.isUp = le.isUp();
                    link.packetsRouted = le.getPacketsRouted();
                    links.add(link);
                }
            }

            String savedAlgo = topologyDao.getConfig("selected_algo");
            if (savedAlgo != null && !savedAlgo.isEmpty()) {
                algoSelector.setValue(savedAlgo);
            }
            String savedCount = topologyDao.getConfig("request_count");
            if (savedCount != null && !savedCount.isEmpty()) {
                tfRequestCount.setText(savedCount);
            }

            selectedNode = nodes.isEmpty() ? null : nodes.get(0);
            selectedLink = null;
            updateInspector(selectedNode);
            render();
            notifyFleetModified();
            log("[DB] Restored full network topology (" + nodes.size() + " nodes, " + links.size() + " links) from SQLite database.");
        } catch (SQLException ex) {
            log("[DB ERROR] Sync from DB failed: " + ex.getMessage());
        }
    }

    private void clearTopology() {
        nodes.clear();
        links.clear();
        packets.clear();
        selectedNode = null;
        selectedLink = null;
        updateInspector(null);
        render();
        autoSaveTopology();
        log("[TOPOLOGY] Canvas cleared.");
    }

    private void initDefaultTopology() {
        TopologyNode.resetIpCounters();
        nodes.clear();
        links.clear();
        packets.clear();

        TopologyNode client1 = new TopologyNode("client-01", "HQ-Mumbai", TopologyNode.NodeType.CLIENT, 80, 240, Location.MUMBAI, 0, 0, 0, 0);
        client1.setClientRateRps(500.0);
        client1.setRequestRamMb(128.0);
        client1.setRequestComplexity(100.0);
        client1.setWorkloadType("Standard Web Application");

        TopologyNode client2 = new TopologyNode("client-02", "EU-Frankfurt", TopologyNode.NodeType.CLIENT, 80, 400, Location.FRANKFURT, 0, 0, 0, 0);
        client2.setClientRateRps(250.0);
        client2.setRequestRamMb(1024.0);
        client2.setRequestComplexity(500.0);
        client2.setWorkloadType("Heavy Compute Batch");

        TopologyNode lb = new TopologyNode("lb-core", "SDSim Core Dispatcher", TopologyNode.NodeType.LOAD_BALANCER, 280, 320, Location.MUMBAI, 16, 3500.0, 64.0, 10000);

        TopologyNode s1 = new TopologyNode("srv-mum-01", "Edge-Mumbai-01", TopologyNode.NodeType.SERVER, 560, 140, Location.MUMBAI, 8, 3000.0, 32.0, 1000);
        TopologyNode s2 = new TopologyNode("srv-mum-02", "Core-Mumbai-02", TopologyNode.NodeType.SERVER, 560, 260, Location.MUMBAI, 32, 3800.0, 128.0, 5000);
        TopologyNode s3 = new TopologyNode("srv-fra-01", "EU-Frankfurt-01", TopologyNode.NodeType.SERVER, 560, 380, Location.FRANKFURT, 16, 3200.0, 64.0, 2000);
        TopologyNode s4 = new TopologyNode("srv-sin-01", "APAC-Singapore-01", TopologyNode.NodeType.SERVER, 560, 500, Location.SINGAPORE, 16, 3200.0, 64.0, 2000);

        nodes.add(client1);
        nodes.add(client2);
        nodes.add(lb);
        nodes.add(s1);
        nodes.add(s2);
        nodes.add(s3);
        nodes.add(s4);

        links.add(new Link(client1, lb, 40.0));
        links.add(new Link(client2, lb, 40.0));
        links.add(new Link(lb, s1, 10.0));
        links.add(new Link(lb, s2, 40.0));
        links.add(new Link(lb, s3, 10.0));
        links.add(new Link(lb, s4, 10.0));

        updateLiveThrottleLabel();
        autoSaveTopology();

        selectedNode = client1;
        selectedLink = null;
        updateInspector(selectedNode);
        render();
    }

    private void initAwsFleetTopology() {
        TopologyNode.resetIpCounters();
        nodes.clear();
        links.clear();
        packets.clear();

        TopologyNode client1 = new TopologyNode("client-mum", "Client-Mumbai", TopologyNode.NodeType.CLIENT, 80, 200, Location.MUMBAI, 0, 0, 0, 0);
        client1.setClientRateRps(600.0);
        client1.setRequestRamMb(128.0);
        client1.setRequestComplexity(100.0);
        client1.setWorkloadType("Standard Web Application");

        TopologyNode client2 = new TopologyNode("client-fra", "Client-Frankfurt", TopologyNode.NodeType.CLIENT, 80, 320, Location.FRANKFURT, 0, 0, 0, 0);
        client2.setClientRateRps(250.0);
        client2.setRequestRamMb(1024.0);
        client2.setRequestComplexity(500.0);
        client2.setWorkloadType("Heavy Compute Batch");

        TopologyNode client3 = new TopologyNode("client-us", "Client-Oregon", TopologyNode.NodeType.CLIENT, 80, 440, Location.US_WEST, 0, 0, 0, 0);
        client3.setClientRateRps(150.0);
        client3.setRequestRamMb(4096.0);
        client3.setRequestComplexity(2000.0);
        client3.setWorkloadType("Heavy AI / LLM Inference");

        TopologyNode lb = new TopologyNode("aws-nlb", "SDSim Cloud NLB", TopologyNode.NodeType.LOAD_BALANCER, 280, 320, Location.MUMBAI, 32, 3800.0, 128.0, 20000);

        TopologyNode s1 = new TopologyNode("i-c6i-4xl", "c6i.4xlarge [Mumbai]", TopologyNode.NodeType.SERVER, 580, 140, Location.MUMBAI, 16, 3500.0, 32.0, 2000);
        TopologyNode s2 = new TopologyNode("i-c7g-8xl", "c7g.8xlarge [Mumbai]", TopologyNode.NodeType.SERVER, 580, 260, Location.MUMBAI, 32, 3000.0, 64.0, 5000);
        TopologyNode s3 = new TopologyNode("i-m6i-4xl", "m6i.4xlarge [Frankfurt]", TopologyNode.NodeType.SERVER, 580, 380, Location.FRANKFURT, 16, 3500.0, 64.0, 2000);
        TopologyNode s4 = new TopologyNode("i-r6i-8xl", "r6i.8xlarge [Oregon]", TopologyNode.NodeType.SERVER, 580, 500, Location.US_WEST, 32, 3500.0, 256.0, 5000);

        nodes.add(client1);
        nodes.add(client2);
        nodes.add(client3);
        nodes.add(lb);
        nodes.add(s1);
        nodes.add(s2);
        nodes.add(s3);
        nodes.add(s4);

        links.add(new Link(client1, lb, 100.0));
        links.add(new Link(client2, lb, 100.0));
        links.add(new Link(client3, lb, 100.0));
        links.add(new Link(lb, s1, 10.0));
        links.add(new Link(lb, s2, 25.0));
        links.add(new Link(lb, s3, 10.0));
        links.add(new Link(lb, s4, 10.0));

        updateLiveThrottleLabel();
        autoSaveTopology();

        selectedNode = client1;
        selectedLink = null;
        updateInspector(selectedNode);
        render();
    }

    private void initEnterpriseTopology() {
        TopologyNode.resetIpCounters();
        nodes.clear();
        links.clear();
        packets.clear();

        TopologyNode client1 = new TopologyNode("client-hq", "HQ-Mumbai", TopologyNode.NodeType.CLIENT, 80, 180, Location.MUMBAI, 0, 0, 0, 0);
        client1.setClientRateRps(600.0);
        client1.setRequestRamMb(32.0);
        client1.setRequestComplexity(30.0);
        client1.setWorkloadType("Lightweight Microservice");

        TopologyNode client2 = new TopologyNode("client-eu", "Branch-EU", TopologyNode.NodeType.CLIENT, 80, 340, Location.FRANKFURT, 0, 0, 0, 0);
        client2.setClientRateRps(300.0);
        client2.setRequestRamMb(128.0);
        client2.setRequestComplexity(100.0);
        client2.setWorkloadType("Standard Web Application");

        TopologyNode client3 = new TopologyNode("client-us", "Branch-US", TopologyNode.NodeType.CLIENT, 80, 500, Location.US_EAST, 0, 0, 0, 0);
        client3.setClientRateRps(200.0);
        client3.setRequestRamMb(8192.0);
        client3.setRequestComplexity(2500.0);
        client3.setWorkloadType("Heavy AI / LLM Inference");

        TopologyNode lb1 = new TopologyNode("lb-primary", "SDSim Master Dispatcher", TopologyNode.NodeType.LOAD_BALANCER, 260, 240, Location.MUMBAI, 32, 3600.0, 128.0, 15000);
        TopologyNode lb2 = new TopologyNode("lb-standby", "SDSim Standby Failover", TopologyNode.NodeType.LOAD_BALANCER, 260, 440, Location.MUMBAI, 32, 3600.0, 128.0, 15000);

        nodes.add(client1);
        nodes.add(client2);
        nodes.add(client3);
        nodes.add(lb1);
        nodes.add(lb2);

        links.add(new Link(client1, lb1, 100.0));
        links.add(new Link(client2, lb1, 100.0));
        links.add(new Link(client3, lb1, 100.0));
        links.add(new Link(client1, lb2, 40.0));
        links.add(new Link(lb1, lb2, 100.0)); // Heartbeat sync link

        Location[] locs = {Location.MUMBAI, Location.BENGALURU, Location.FRANKFURT, Location.SINGAPORE, Location.TOKYO, Location.US_EAST};
        int[] coresArr = {16, 32, 16, 32, 64, 32};
        double[] ramArr = {64.0, 128.0, 64.0, 128.0, 256.0, 128.0};

        for (int i = 0; i < 6; i++) {
            TopologyNode s = new TopologyNode("ent-srv-" + (i + 1), "Blade-0" + (i + 1) + " [" + locs[i].name() + "]", TopologyNode.NodeType.SERVER, 580, 100 + i * 85, locs[i], coresArr[i], 3400.0, ramArr[i], 3000);
            nodes.add(s);
            links.add(new Link(lb1, s, 25.0));
        }

        updateLiveThrottleLabel();
        autoSaveTopology();

        selectedNode = client1;
        selectedLink = null;
        updateInspector(selectedNode);
        render();
    }

    private void render() {
        GraphicsContext gc = canvas.getGraphicsContext2D();
        double w = canvas.getWidth();
        double h = canvas.getHeight();

        // 1. Scientific CAD Grid
        gc.setFill(Color.web("#f8fafd"));
        gc.fillRect(0, 0, w, h);

        gc.setStroke(Color.web("#e2e8f0"));
        gc.setLineWidth(1.0);
        for (double x = 0; x < w; x += 40) gc.strokeLine(x, 0, x, h);
        for (double y = 0; y < h; y += 40) gc.strokeLine(0, y, w, y);

        // 2. Render Cable Links
        for (Link link : links) {
            double sx = link.source.getX(), sy = link.source.getY();
            double tx = link.target.getX(), ty = link.target.getY();

            if (!link.isUp) {
                gc.setStroke(Color.web("#dc3545"));
                gc.setLineWidth(2.5);
                gc.setLineDashes(6, 6);
            } else if (link == selectedLink) {
                gc.setStroke(Color.web("#005a9c"));
                gc.setLineWidth(3.5);
                gc.setLineDashes(null);
            } else {
                gc.setStroke(Color.web("#708090"));
                gc.setLineWidth(2.0);
                gc.setLineDashes(null);
            }
            gc.strokeLine(sx, sy, tx, ty);
            gc.setLineDashes(null);

            // Midpoint label
            double midX = (sx + tx) / 2;
            double midY = (sy + ty) / 2;
            gc.setFill(Color.web("#ffffff"));
            gc.fillRect(midX - 35, midY - 9, 70, 18);
            gc.setStroke(link.isUp ? Color.web("#005a9c") : Color.web("#dc3545"));
            gc.setLineWidth(1.0);
            gc.strokeRect(midX - 35, midY - 9, 70, 18);

            gc.setFill(link.isUp ? Color.web("#005a9c") : Color.web("#dc3545"));
            gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", javafx.scene.text.FontWeight.BOLD, 9));
            gc.fillText(link.getLabel(), midX - 30, midY + 4);
        }

        // 3. Render Rubber-Band Wire if Cable Tool Active
        if (isConnectingLink && connectSourceNode != null) {
            gc.setStroke(Color.web("#d97706"));
            gc.setLineWidth(2.0);
            gc.setLineDashes(4, 4);
            gc.strokeLine(connectSourceNode.getX(), connectSourceNode.getY(), currentMouseX, currentMouseY);
            gc.setLineDashes(null);

            // Highlight source node
            gc.setStroke(Color.web("#d97706"));
            gc.setLineWidth(2.0);
            gc.strokeOval(connectSourceNode.getX() - 35, connectSourceNode.getY() - 35, 70, 70);
        }

        // 4. Render Animated Data Packets
        for (AnimatedPacket p : packets) {
            double sx = p.link.source.getX(), sy = p.link.source.getY();
            double tx = p.link.target.getX(), ty = p.link.target.getY();
            double px, py;
            if (p.isReturnPacket) {
                px = tx + (sx - tx) * p.progress;
                py = ty + (sy - ty) * p.progress;
            } else {
                px = sx + (tx - sx) * p.progress;
                py = sy + (ty - sy) * p.progress;
            }

            Color packetColor = p.isDropped ? Color.web("#dc3545") :
                    (p.isReturnPacket ? Color.web("#10b981") : Color.web("#005a9c"));

            gc.setFill(packetColor);
            gc.fillOval(px - 4, py - 4, 8, 8);
            gc.setFill(Color.web("#ffffff"));
            gc.fillOval(px - 2, py - 2, 4, 4);
        }

        // 5. Render Nodes
        for (TopologyNode n : nodes) {
            renderNode(gc, n);
        }

        // 6. Selected Node Bounding Box with CAD anchor handles
        if (selectedNode != null) {
            double bx = selectedNode.getX() - 55;
            double by = selectedNode.getY() - 35;
            double bw = 110;
            double bh = 70;

            gc.setStroke(Color.web("#005a9c"));
            gc.setLineWidth(1.5);
            gc.setLineDashes(4, 4);
            gc.strokeRect(bx, by, bw, bh);
            gc.setLineDashes(null);

            // 4 corner handles (GNS3 CAD style)
            gc.setFill(Color.web("#005a9c"));
            gc.fillRect(bx - 3, by - 3, 6, 6);
            gc.fillRect(bx + bw - 3, by - 3, 6, 6);
            gc.fillRect(bx - 3, by + bh - 3, 6, 6);
            gc.fillRect(bx + bw - 3, by + bh - 3, 6, 6);
        }

        // 7. Floating Guidance Banner for Cable Connect Mode
        if (isConnectingLink) {
            double bannerW = Math.min(680, w - 40);
            double bannerH = 28;
            double bannerX = (w - bannerW) / 2.0;
            double bannerY = 10;

            gc.setFill(Color.web("#fffbeb"));
            gc.fillRect(bannerX, bannerY, bannerW, bannerH);
            gc.setStroke(Color.web("#d97706"));
            gc.setLineWidth(1.5);
            gc.strokeRect(bannerX, bannerY, bannerW, bannerH);

            gc.setFill(Color.web("#92400e"));
            gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", javafx.scene.text.FontWeight.BOLD, 10));
            String guideText = (connectSourceNode == null)
                    ? "[CABLE CONNECT ACTIVE] Step 1: Click source device (Client or Load Balancer). Press ESC to cancel."
                    : "[CABLE CONNECT ACTIVE] Step 2: Source [" + connectSourceNode.getName() + "] selected -> Click target device to connect. Press ESC to cancel.";
            gc.fillText(guideText, bannerX + 14, bannerY + 18);
        }
    }

    private void renderNode(GraphicsContext gc, TopologyNode n) {
        double x = n.getX(), y = n.getY();

        switch (n.getType()) {
            case CLIENT:
                boolean isClientActive = "ACTIVE".equalsIgnoreCase(n.getStatus());
                gc.setFill(Color.web("#ffffff"));
                gc.fillRect(x - 44, y - 26, 88, 52);
                gc.setStroke(isClientActive ? Color.web("#005a9c") : Color.web("#94a3b8"));
                gc.setLineWidth(1.5);
                gc.strokeRect(x - 44, y - 26, 88, 52);

                // LED status circle
                gc.setFill(isClientActive ? Color.web("#22c55e") : Color.web("#ef4444"));
                gc.fillOval(x - 38, y - 20, 6, 6);

                gc.setFill(Color.web("#005a9c"));
                gc.setFont(javafx.scene.text.Font.font("Arial", javafx.scene.text.FontWeight.BOLD, 9));
                String cTitle = n.getName().length() > 12 ? n.getName().substring(0, 10) + ".." : n.getName();
                gc.fillText(cTitle, x - 28, y - 14);

                gc.setFill(Color.web("#495057"));
                gc.setFont(javafx.scene.text.Font.font("Arial", 8));
                gc.fillText(n.getLocation().name(), x - 38, y - 2);

                gc.setFill(isClientActive ? Color.web("#166534") : Color.web("#dc2626"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", javafx.scene.text.FontWeight.BOLD, 8));
                if (isClientActive) {
                    gc.fillText(String.format("RATE: %.0f r/s", n.getClientRateRps()), x - 38, y + 9);
                    gc.setFill(Color.web("#475569"));
                    gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 7));
                    gc.fillText(n.getWorkloadBadge(), x - 38, y + 20);
                } else {
                    gc.fillText("[OFFLINE]", x - 38, y + 14);
                }
                break;

            case LOAD_BALANCER:
                gc.setFill(Color.web("#005a9c"));
                gc.fillRect(x - 52, y - 28, 104, 56);
                gc.setStroke(Color.web("#00365e"));
                gc.setLineWidth(1.5);
                gc.strokeRect(x - 52, y - 28, 104, 56);

                gc.setFill(Color.web("#ffffff"));
                gc.setFont(javafx.scene.text.Font.font("Arial", javafx.scene.text.FontWeight.BOLD, 10));
                gc.fillText("SDSim CORE LB", x - 44, y - 8);

                gc.setFill(Color.web("#d0e1fd"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 8));
                gc.fillText("VIP: " + n.getIpAddress(), x - 44, y + 6);
                String algoText = (algoSelector != null && algoSelector.getValue() != null)
                        ? algoSelector.getValue().split(" ")[0] : "P2C-EWMA";
                gc.fillText(algoText, x - 44, y + 18);
                break;

            case SERVER:
                gc.setFill(Color.web("#ffffff"));
                gc.fillRect(x - 48, y - 26, 96, 52);

                Color borderColor = "ACTIVE".equalsIgnoreCase(n.getStatus()) ? Color.web("#005a9c") :
                        ("DRAINING".equalsIgnoreCase(n.getStatus()) ? Color.web("#f59e0b") : Color.web("#d9534f"));
                gc.setStroke(borderColor);
                gc.setLineWidth(1.5);
                gc.strokeRect(x - 48, y - 26, 96, 52);

                Color ledColor = "ACTIVE".equalsIgnoreCase(n.getStatus()) ? Color.web("#28a745") :
                        ("DRAINING".equalsIgnoreCase(n.getStatus()) ? Color.web("#f59e0b") : Color.web("#dc3545"));
                gc.setFill(ledColor);
                gc.fillOval(x - 42, y - 18, 6, 6);

                gc.setFill(Color.web("#005a9c"));
                gc.setFont(javafx.scene.text.Font.font("Arial", javafx.scene.text.FontWeight.BOLD, 9));
                gc.fillText(n.getName(), x - 32, y - 12);

                gc.setFill(Color.web("#495057"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 8));
                gc.fillText(n.getCores() + "c / " + (int) n.getRamGb() + "G / " + n.getLocation().name(), x - 40, y - 1);

                // Queue depth and drops telemetry line
                gc.setFill(n.getTotalDropped() > 0 ? Color.web("#dc3545") : Color.web("#64748b"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 7));
                gc.fillText(String.format("Q:%d/%d | Drop:%d", n.getCurrentQueueDepth(), n.getQueueLimit(), n.getTotalDropped()), x - 40, y + 8);

                // Segmented green hardware capacity bar inside server box
                double load = n.getCurrentLoadPercent();
                gc.setFill(Color.web("#e2e8f0"));
                gc.fillRect(x - 40, y + 12, 80, 6);
                gc.setStroke(Color.web("#b0c4de"));
                gc.strokeRect(x - 40, y + 12, 80, 6);

                Color barColor = load > 85.0 ? Color.web("#d9534f") : Color.web("#2e7d32");
                gc.setFill(barColor);
                gc.fillRect(x - 40, y + 12, (80 * (load / 100.0)), 6);

                gc.setFill(Color.web("#212529"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", javafx.scene.text.FontWeight.BOLD, 7));
                gc.fillText(String.format("%.0f%%", load), x + 16, y + 24);
                break;

            case CLOUD_REGION:
                gc.setFill(Color.web("#f1f5f9"));
                gc.fillRect(x - 45, y - 22, 90, 44);
                gc.setStroke(Color.web("#475569"));
                gc.setLineWidth(1.5);
                gc.strokeRect(x - 45, y - 22, 90, 44);

                gc.setFill(Color.web("#1e293b"));
                gc.setFont(javafx.scene.text.Font.font("Arial", javafx.scene.text.FontWeight.BOLD, 9));
                gc.fillText("CLOUD REGION", x - 35, y - 4);
                gc.setFill(Color.web("#475569"));
                gc.setFont(javafx.scene.text.Font.font("DejaVu Sans Mono", 8));
                gc.fillText(n.getRegion(), x - 25, y + 10);
                break;
        }
    }
}
