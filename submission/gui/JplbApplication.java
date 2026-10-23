package submission.gui;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import submission.db.DatabaseManager;

/**
 * Main JavaFX Application for JPLB (Java Parallel Load Balancer).
 * Styled as the Barracuda Load Balancer 640 Scientific Appliance.
 * Fulfills Unit 5 JavaFX Requirements:
 * - Application lifecycle: init(), start(), stop()
 * - Primary windows using Stage
 * - Layout Management: BorderPane, VBox, HBox, GridPane, StackPane
 * - UI Controls & Events: Label, TextField, Button, TextArea, CheckBox, ComboBox, TableView
 * - Event handlers & listeners
 * - Input validation & Alert dialogs
 */
public class JplbApplication extends Application {

    private TopologyCanvasView topologyView;
    private BarracudaFleetView fleetView;
    private GrafanaDashboardView grafanaView;
    private BenchmarkArenaView benchmarkView;

    private TextArea terminalConsole;
    private Label lblEngineStatus;
    private Label lblDbStatus;

    @Override
    public void init() throws Exception {
        DatabaseManager.getInstance().initializeSchema();
    }

    @Override
    public void start(Stage primaryStage) {
        primaryStage.setTitle("Barracuda Networks Load Balancer 640 - Scientific Simulation Edition");

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #e9edf2;");

        // Top: Appliance Masthead + Tier Navigation + MenuBar
        VBox topContainer = new VBox();
        topContainer.getChildren().addAll(createMenuBar(primaryStage), createApplianceMasthead(), createPrimaryNavBar());
        root.setTop(topContainer);

        // Center: TabPane housing all major studios
        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        topologyView = new TopologyCanvasView();
        fleetView = new BarracudaFleetView();
        grafanaView = new GrafanaDashboardView();
        benchmarkView = new BenchmarkArenaView();

        // Wire console logger
        topologyView.setLogger(this::logToTerminal);

        // Wire simulation completion across all views
        topologyView.setOnSimulationComplete(stats -> {
            Platform.runLater(() -> {
                grafanaView.updateFromStats(stats);
                fleetView.loadServersFromDatabase();
                benchmarkView.loadRunsFromDatabase();
                logToTerminal(String.format("[TELEMETRY] Broadcasted %s run to Grafana and Benchmark Arena.", stats.algorithmName));
            });
        });

        // Wire bidirectional synchronization between Topology Canvas and Fleet Manager
        topologyView.setOnFleetModified(() -> {
            Platform.runLater(() -> fleetView.loadServersFromDatabase());
        });

        fleetView.setOnFleetModified(() -> {
            Platform.runLater(() -> topologyView.syncFromDatabase());
        });

        benchmarkView.setOnBenchmarkCompleted(() -> {
            Platform.runLater(() -> {
                grafanaView.loadTelemetryFromDatabase();
                logToTerminal("[TELEMETRY] Benchmark Arena completed runs; Grafana telemetry reloaded.");
            });
        });

        // Wire direct tab navigation from Topology HUD to Telemetry Charts
        topologyView.setTabNavigator(tabIndex -> {
            Platform.runLater(() -> {
                if (tabIndex >= 0 && tabIndex < tabPane.getTabs().size()) {
                    tabPane.getSelectionModel().select(tabIndex);
                }
            });
        });

        Tab tabTopology = new Tab("1. Topology Studio (Build & Simulate)", topologyView);
        Tab tabFleet = new Tab("2. Fleet Manager (Server Health & Database)", fleetView);
        Tab tabGrafana = new Tab("3. Telemetry & Analytics (Performance Charts)", grafanaView);
        Tab tabBenchmark = new Tab("4. Algorithm Arena (Multi-Algorithm Benchmark)", benchmarkView);

        tabPane.getTabs().addAll(tabTopology, tabFleet, tabGrafana, tabBenchmark);
        root.setCenter(tabPane);

        // Bottom: Scientific Terminal Console Dock
        root.setBottom(createConsoleDock());

        Scene scene = new Scene(root, 1280, 840);
        String css = getClass().getResource("scientific_theme.css").toExternalForm();
        scene.getStylesheets().add(css);

        primaryStage.setScene(scene);
        primaryStage.show();

        logToTerminal("[SYSTEM] Barracuda Load Balancer 640 simulator initialized.");
        logToTerminal("[DB] SQLite connected: " + DatabaseManager.getInstance().getDbUrl());
        logToTerminal("[ENGINE] Discrete-event kernel online.");
    }

    @Override
    public void stop() throws Exception {
        Platform.exit();
    }

    private MenuBar createMenuBar(Stage stage) {
        MenuBar menuBar = new MenuBar();
        menuBar.setStyle("-fx-background-color: #f1f5f9; -fx-border-color: #d1dde8; -fx-border-width: 0 0 1 0;");

        Menu menuFile = new Menu("File");
        MenuItem itemSyncDb = new MenuItem("Sync All to SQLite");
        itemSyncDb.setOnAction(e -> {
            topologyView.syncTopologyToDatabase();
            fleetView.loadServersFromDatabase();
            benchmarkView.loadRunsFromDatabase();
            grafanaView.loadTelemetryFromDatabase();
            logToTerminal("[DB] Database synchronized across all views.");
        });

        MenuItem itemClearDb = new MenuItem("Clear Database Tables");
        itemClearDb.setOnAction(e -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Clear all servers, benchmark runs, and logs?", ButtonType.YES, ButtonType.NO);
            confirm.showAndWait();
            if (confirm.getResult() == ButtonType.YES) {
                DatabaseManager.getInstance().clearAllData();
                fleetView.loadServersFromDatabase();
                benchmarkView.loadRunsFromDatabase();
                logToTerminal("[DB] Database cleared.");
            }
        });

        MenuItem itemExit = new MenuItem("Exit");
        itemExit.setOnAction(e -> stage.close());
        menuFile.getItems().addAll(itemSyncDb, itemClearDb, new SeparatorMenuItem(), itemExit);

        Menu menuHelp = new Menu("Help");
        MenuItem itemAbout = new MenuItem("About Load Balancer 640");
        itemAbout.setOnAction(e -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("About Load Balancer 640");
            alert.setHeaderText("Barracuda Networks Load Balancer 640 - Scientific Edition");
            alert.setContentText("A scientific discrete-event load balancer simulator with SOTA algorithms (P2C-EWMA, HPX, PLGO), GNS3 topology modeling, and SQLite JDBC persistence.");
            alert.showAndWait();
        });
        menuHelp.getItems().add(itemAbout);

        menuBar.getMenus().addAll(menuFile, menuHelp);
        return menuBar;
    }

    private HBox createApplianceMasthead() {
        HBox masthead = new HBox(12);
        masthead.setAlignment(Pos.CENTER_LEFT);
        masthead.getStyleClass().add("appliance-masthead");

        // Barracuda Brand Text
        Label lblLogo = new Label("BARRACUDA");
        lblLogo.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #005a9c;");

        Label lblNetworks = new Label("NETWORKS");
        lblNetworks.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #666666; -fx-padding: 8 0 0 0;");

        Label lblModel = new Label("LOAD BALANCER 640");
        lblModel.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #005a9c; -fx-padding: 8 0 0 0;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // Right side: User, Log Off, Search
        Label lblUser = new Label("guest");
        lblUser.setStyle("-fx-font-weight: bold; -fx-text-fill: #005a9c;");

        Hyperlink linkLogoff = new Hyperlink("Log Off");
        linkLogoff.setStyle("-fx-text-fill: #005a9c; -fx-font-size: 11px;");

        TextField tfSearch = new TextField();
        tfSearch.setPromptText("Search...");
        tfSearch.setPrefWidth(120);

        lblEngineStatus = new Label("ENGINE: ACTIVE");
        lblEngineStatus.getStyleClass().add("status-badge-ok");

        lblDbStatus = new Label("SQLITE: CONNECTED");
        lblDbStatus.getStyleClass().add("status-badge-ok");

        masthead.getChildren().addAll(lblLogo, lblNetworks, lblModel, spacer, lblUser, new Label("|"), linkLogoff, tfSearch, lblEngineStatus, lblDbStatus);
        return masthead;
    }

    private HBox createPrimaryNavBar() {
        HBox nav = new HBox(4);
        nav.setAlignment(Pos.CENTER_LEFT);
        nav.getStyleClass().add("primary-nav-bar");

        Button btnBasic = new Button("BASIC");
        btnBasic.getStyleClass().add("primary-tab-button");
        btnBasic.setStyle("-fx-background-color: #00365e;"); // Selected look

        Button btnWebsites = new Button("WEBSITES");
        btnWebsites.getStyleClass().add("primary-tab-button");

        Button btnAdvanced = new Button("ADVANCED");
        btnAdvanced.getStyleClass().add("primary-tab-button");

        nav.getChildren().addAll(btnBasic, btnWebsites, btnAdvanced);
        return nav;
    }

    private TitledPane createConsoleDock() {
        VBox box = new VBox(6);
        box.setPadding(new Insets(6));
        box.setStyle("-fx-background-color: #ffffff;");

        terminalConsole = new TextArea();
        terminalConsole.setEditable(false);
        terminalConsole.setPrefRowCount(4);
        terminalConsole.getStyleClass().add("terminal-area");

        HBox actions = new HBox(8);
        actions.setAlignment(Pos.CENTER_RIGHT);

        Button btnClear = new Button("Clear Console");
        btnClear.setOnAction(e -> terminalConsole.clear());

        actions.getChildren().add(btnClear);
        box.getChildren().addAll(terminalConsole, actions);

        TitledPane pane = new TitledPane("EVENT LOG & APPLIANCE TELEMETRY CONSOLE", box);
        pane.setExpanded(false);
        pane.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        return pane;
    }

    public void logToTerminal(String msg) {
        Platform.runLater(() -> {
            if (terminalConsole != null) {
                terminalConsole.appendText(msg + "\n");
            }
        });
    }

    public static void main(String[] args) {
        launch(args);
    }
}
