package submission.gui;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import submission.Location;
import submission.db.DatabaseManager;
import submission.db.ServerDAO;
import submission.db.ServerDAOImpl;
import submission.db.ServerEntity;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fleet Manager and Server Health Interface for SDSim Appliance.
 * Implements:
 * - Appliance telemetry: Operating Servers gauge, System Load, Fan Speed, CPU Temp, Network Port LEDs.
 * - Server Fleet TableView with custom status indicators and action buttons.
 * - Form management with input validation and Alert dialogs (Unit 5).
 * - Full SQLite database integration via ServerDAO (Unit 4).
 */
public class FleetManagerView extends BorderPane {

    private final ServerDAO serverDao = new ServerDAOImpl(DatabaseManager.getInstance());
    private final TableView<ServerEntity> tableView = new TableView<>();
    private final ObservableList<ServerEntity> serverList = FXCollections.observableArrayList();
    private final Map<String, LiveTelemetrySnapshot.ServerHealth> liveServerHealthMap = new HashMap<>();
    private final Label[] portLeds = new Label[8];

    // Appliance HUD Labels
    private final Label operatingServersVal = new Label("0 / 0");
    private final ProgressBar operatingServersBar = new ProgressBar(0.0);
    private final Label fanSpeedVal = new Label("5,280 RPM");
    private final Label cpuTempVal = new Label("24.8 C");
    private final Label systemLoadVal = new Label("< 1%");

    // Add Server Form Controls
    private final TextField tfName = new TextField();
    private final ComboBox<String> cbRegion = new ComboBox<>();
    private final TextField tfCores = new TextField("8");
    private final TextField tfRam = new TextField("32.0");
    private final ComboBox<String> cbStatus = new ComboBox<>();

    private Runnable onFleetModifiedCallback;

    public void setOnFleetModified(Runnable callback) {
        this.onFleetModifiedCallback = callback;
    }

    private void notifyFleetModified() {
        if (onFleetModifiedCallback != null) {
            onFleetModifiedCallback.run();
        }
    }

    public FleetManagerView() {
        setPadding(new Insets(12));
        setStyle("-fx-background-color: #e9edf2;");

        setTop(createApplianceHeaderAndHud());
        setCenter(createTableArea());
        setBottom(createAddServerForm());

        loadServersFromDatabase();
    }

    private VBox createApplianceHeaderAndHud() {
        VBox topBox = new VBox(8);
        topBox.setPadding(new Insets(0, 0, 8, 0));

        // Appliance Top Sub-Header
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-background-color: #dce7f0; -fx-border-color: #b8cddc; -fx-border-width: 0 0 1 0; -fx-padding: 6 12 6 12;");

        Label brand = new Label("SERVER HEALTH & REAL SERVERS");
        brand.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 13px; -fx-text-fill: #005a9c; -fx-font-weight: bold;");

        Label mode = new Label("[ VIRTUAL IP: 10.0.0.1 - SERVICE PORTS: 80, 443 ]");
        mode.setStyle("-fx-font-size: 11px; -fx-text-fill: #495057;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnRefresh = new Button("Sync from SQLite");
        btnRefresh.setOnAction(e -> loadServersFromDatabase());

        Button btnSeed = new Button("Seed Multi-Region Fleet");
        btnSeed.getStyleClass().add("button-primary");
        btnSeed.setOnAction(e -> seedFleet());

        header.getChildren().addAll(brand, mode, spacer, btnRefresh, btnSeed);

        // Telemetry Grid (SDSim Hardware Performance Statistics Panel)
        GridPane hud = new GridPane();
        hud.setHgap(16);
        hud.setVgap(8);
        hud.setPadding(new Insets(10, 14, 10, 14));
        hud.setStyle("-fx-background-color: #ffffff; -fx-border-color: #005a9c; -fx-border-width: 1;");

        // Column 1: Operating Servers
        Label lblOp = new Label("Active Fleet Nodes:");
        lblOp.setStyle("-fx-font-weight: bold; -fx-text-fill: #495057; -fx-font-size: 11px;");
        operatingServersBar.setPrefWidth(140);
        operatingServersBar.getStyleClass().add("hardware-bar");
        operatingServersVal.setStyle("-fx-font-weight: bold; -fx-text-fill: #1b5e20; -fx-font-family: monospace;");
        HBox opBox = new HBox(8, operatingServersBar, operatingServersVal);
        opBox.setAlignment(Pos.CENTER_LEFT);

        hud.add(lblOp, 0, 0);
        hud.add(opBox, 0, 1);

        // Column 2: System Load & Fan Speed
        Label lblLoad = new Label("System Load: ");
        lblLoad.setStyle("-fx-font-weight: bold; -fx-text-fill: #495057; -fx-font-size: 11px;");
        systemLoadVal.setStyle("-fx-text-fill: #005a9c; -fx-font-weight: bold;");
        HBox loadBox = new HBox(4, lblLoad, systemLoadVal);

        Label lblFan = new Label("Cooling Fans: ");
        lblFan.setStyle("-fx-font-weight: bold; -fx-text-fill: #495057; -fx-font-size: 11px;");
        fanSpeedVal.setStyle("-fx-text-fill: #005a9c; -fx-font-family: monospace;");
        HBox fanBox = new HBox(4, lblFan, fanSpeedVal);

        hud.add(loadBox, 1, 0);
        hud.add(fanBox, 1, 1);

        // Column 3: CPU Temp & Firmware
        Label lblTemp = new Label("Chassis Temp (model): ");
        lblTemp.setStyle("-fx-font-weight: bold; -fx-text-fill: #495057; -fx-font-size: 11px;");
        cpuTempVal.setStyle("-fx-text-fill: #1b5e20; -fx-font-weight: bold;");
        HBox tempBox = new HBox(4, lblTemp, cpuTempVal);

        Label lblVip = new Label("Virtual IP: 10.0.0.1 (Ports: 80, 443)");
        lblVip.setStyle("-fx-text-fill: #495057; -fx-font-size: 11px;");

        hud.add(tempBox, 2, 0);
        hud.add(lblVip, 2, 1);

        // Column 4: Physical Ethernet NIC Ports (Ports 1-8 LEDs)
        Label lblPorts = new Label("Physical NIC Interfaces:");
        lblPorts.setStyle("-fx-font-weight: bold; -fx-text-fill: #495057; -fx-font-size: 11px;");
        HBox portsBox = new HBox(4);
        for (int p = 1; p <= 8; p++) {
            Label led = new Label("P" + p);
            led.setStyle("-fx-background-color: #14532d; -fx-text-fill: #86efac; -fx-font-size: 9px; " +
                    "-fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #166534; -fx-border-width: 1;");
            portsBox.getChildren().add(led);
            portLeds[p - 1] = led;
        }

        hud.add(lblPorts, 3, 0);
        hud.add(portsBox, 3, 1);

        topBox.getChildren().addAll(header, hud);
        return topBox;
    }

    private VBox createTableArea() {
        VBox box = new VBox(8);
        VBox.setVgrow(tableView, Priority.ALWAYS);

        // Table Columns
        TableColumn<ServerEntity, String> colId = new TableColumn<>("Node ID");
        colId.setCellValueFactory(new PropertyValueFactory<>("id"));
        colId.setPrefWidth(75);

        TableColumn<ServerEntity, String> colName = new TableColumn<>("Server Name");
        colName.setCellValueFactory(new PropertyValueFactory<>("name"));
        colName.setPrefWidth(135);

        TableColumn<ServerEntity, String> colRegion = new TableColumn<>("Region");
        colRegion.setCellValueFactory(new PropertyValueFactory<>("region"));
        colRegion.setPrefWidth(95);

        TableColumn<ServerEntity, Integer> colCores = new TableColumn<>("CPU Cores");
        colCores.setCellValueFactory(new PropertyValueFactory<>("cpuCores"));
        colCores.setPrefWidth(70);

        TableColumn<ServerEntity, Double> colRam = new TableColumn<>("RAM (GB)");
        colRam.setCellValueFactory(new PropertyValueFactory<>("ramGb"));
        colRam.setPrefWidth(70);

        TableColumn<ServerEntity, String> colStatus = new TableColumn<>("Config Status");
        colStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
        colStatus.setPrefWidth(85);
        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label badge = new Label(item);
                    if (item.equalsIgnoreCase("ACTIVE")) {
                        badge.getStyleClass().add("status-badge-ok");
                    } else if (item.equalsIgnoreCase("MAINTENANCE") || item.equalsIgnoreCase("DRAINING")) {
                        badge.getStyleClass().add("status-badge-busy");
                    } else {
                        badge.getStyleClass().add("status-badge-off");
                    }
                    setGraphic(badge);
                    setAlignment(Pos.CENTER);
                }
            }
        });

        // 1. Live CPU Load Column (Real-time progress bar + percent)
        TableColumn<ServerEntity, String> colLiveLoad = new TableColumn<>("Live CPU Load");
        colLiveLoad.setPrefWidth(125);
        colLiveLoad.setCellValueFactory(param -> new SimpleStringProperty(param.getValue().getId()));
        colLiveLoad.setCellFactory(col -> new TableCell<>() {
            private final ProgressBar bar = new ProgressBar(0.0);
            private final Label lbl = new Label("Idle");
            private final HBox cellBox = new HBox(6, bar, lbl);
            {
                bar.setPrefWidth(60);
                bar.setPrefHeight(12);
                cellBox.setAlignment(Pos.CENTER_LEFT);
                lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px;");
            }
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                if (empty || id == null) {
                    setGraphic(null);
                } else {
                    LiveTelemetrySnapshot.ServerHealth sh = getHealthFor(id);
                    if (sh != null) {
                        double pct = sh.cpuUtilizationPercent;
                        bar.setProgress(Math.min(1.0, Math.max(0.0, pct / 100.0)));
                        lbl.setText(String.format("%4.1f%%", pct));
                        if (pct >= 85.0) {
                            bar.setStyle("-fx-accent: #ef4444;");
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #ef4444; -fx-font-weight: bold;");
                        } else if (pct >= 60.0) {
                            bar.setStyle("-fx-accent: #f59e0b;");
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #d97706; -fx-font-weight: bold;");
                        } else {
                            bar.setStyle("-fx-accent: #22c55e;");
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #15803d; -fx-font-weight: bold;");
                        }
                    } else {
                        bar.setProgress(0.0);
                        bar.setStyle("-fx-accent: #94a3b8;");
                        lbl.setText("Idle");
                        lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #64748b;");
                    }
                    setGraphic(cellBox);
                }
            }
        });

        // 2. Live Backlog Queue Depth Column
        TableColumn<ServerEntity, String> colLiveQueue = new TableColumn<>("Queue Depth");
        colLiveQueue.setPrefWidth(95);
        colLiveQueue.setCellValueFactory(param -> new SimpleStringProperty(param.getValue().getId()));
        colLiveQueue.setCellFactory(col -> new TableCell<>() {
            private final Label lbl = new Label("-");
            {
                lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 11px;");
                setAlignment(Pos.CENTER);
            }
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                if (empty || id == null) {
                    setGraphic(null);
                } else {
                    LiveTelemetrySnapshot.ServerHealth sh = getHealthFor(id);
                    if (sh != null) {
                        lbl.setText(String.format("%,d / %,d", sh.currentQueueDepth, sh.queueLimit));
                        if (sh.currentQueueDepth >= sh.queueLimit * 0.8) {
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 11px; -fx-text-fill: #b91c1c; -fx-font-weight: bold;");
                        } else if (sh.currentQueueDepth > 0) {
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 11px; -fx-text-fill: #b45309; -fx-font-weight: bold;");
                        } else {
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 11px; -fx-text-fill: #15803d;");
                        }
                    } else {
                        lbl.setText("0 / -");
                        lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 11px; -fx-text-fill: #94a3b8;");
                    }
                    setGraphic(lbl);
                }
            }
        });

        // 3. Live Health Diagnostics Badge Column
        TableColumn<ServerEntity, String> colLiveHealth = new TableColumn<>("Health State");
        colLiveHealth.setPrefWidth(110);
        colLiveHealth.setCellValueFactory(param -> new SimpleStringProperty(param.getValue().getId()));
        colLiveHealth.setCellFactory(col -> new TableCell<>() {
            private final Label badge = new Label("STANDBY");
            {
                setAlignment(Pos.CENTER);
            }
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                if (empty || id == null) {
                    setGraphic(null);
                } else {
                    LiveTelemetrySnapshot.ServerHealth sh = getHealthFor(id);
                    if (sh != null) {
                        badge.setText(sh.liveHealth);
                        if ("HEALTHY".equalsIgnoreCase(sh.liveHealth)) {
                            badge.setStyle("-fx-background-color: #dcfce7; -fx-text-fill: #15803d; -fx-font-weight: bold; -fx-font-size: 10px; -fx-padding: 2 6 2 6; -fx-background-radius: 3; -fx-border-color: #86efac; -fx-border-width: 1;");
                        } else if ("STRESSED".equalsIgnoreCase(sh.liveHealth)) {
                            badge.setStyle("-fx-background-color: #fef3c7; -fx-text-fill: #b45309; -fx-font-weight: bold; -fx-font-size: 10px; -fx-padding: 2 6 2 6; -fx-background-radius: 3; -fx-border-color: #fcd34d; -fx-border-width: 1;");
                        } else if ("CRITICAL".equalsIgnoreCase(sh.liveHealth)) {
                            badge.setStyle("-fx-background-color: #fee2e2; -fx-text-fill: #b91c1c; -fx-font-weight: bold; -fx-font-size: 10px; -fx-padding: 2 6 2 6; -fx-background-radius: 3; -fx-border-color: #fca5a5; -fx-border-width: 1;");
                        } else {
                            badge.setStyle("-fx-background-color: #f1f5f9; -fx-text-fill: #64748b; -fx-font-weight: bold; -fx-font-size: 10px; -fx-padding: 2 6 2 6; -fx-background-radius: 3;");
                        }
                    } else {
                        badge.setText("STANDBY");
                        badge.setStyle("-fx-background-color: #f1f5f9; -fx-text-fill: #94a3b8; -fx-font-size: 10px; -fx-padding: 2 6 2 6; -fx-background-radius: 3;");
                    }
                    setGraphic(badge);
                }
            }
        });

        // 4. Live Completed / Drops Throughput Column
        TableColumn<ServerEntity, String> colLiveThroughput = new TableColumn<>("Completed / Drops");
        colLiveThroughput.setPrefWidth(125);
        colLiveThroughput.setCellValueFactory(param -> new SimpleStringProperty(param.getValue().getId()));
        colLiveThroughput.setCellFactory(col -> new TableCell<>() {
            private final Label lbl = new Label("-");
            {
                lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px;");
                setAlignment(Pos.CENTER);
            }
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                if (empty || id == null) {
                    setGraphic(null);
                } else {
                    LiveTelemetrySnapshot.ServerHealth sh = getHealthFor(id);
                    if (sh != null) {
                        lbl.setText(String.format("%,d ok | %,d drop", sh.totalCompleted, sh.totalDropped));
                        if (sh.totalDropped > 0) {
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #b91c1c; -fx-font-weight: bold;");
                        } else {
                            lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #15803d;");
                        }
                    } else {
                        lbl.setText("-");
                        lbl.setStyle("-fx-font-family: monospace; -fx-font-size: 10px; -fx-text-fill: #94a3b8;");
                    }
                    setGraphic(lbl);
                }
            }
        });

        TableColumn<ServerEntity, String> colAction = new TableColumn<>("Actions");
        colAction.setPrefWidth(190);
        colAction.setCellValueFactory(param -> new SimpleStringProperty(param.getValue().getId()));
        colAction.setCellFactory(col -> new TableCell<>() {
            private final Button btnActive = new Button("Active");
            private final Button btnDrain = new Button("Drain");
            private final Button btnDelete = new Button("Delete");

            {
                btnActive.setStyle("-fx-font-size: 10px; -fx-padding: 3 6 3 6;");
                btnDrain.setStyle("-fx-font-size: 10px; -fx-padding: 3 6 3 6;");
                btnDelete.setStyle("-fx-font-size: 10px; -fx-padding: 3 6 3 6; -fx-text-fill: #ef4444;");

                btnActive.setOnAction(e -> {
                    ServerEntity s = getTableView().getItems().get(getIndex());
                    updateServerStatus(s, "ACTIVE");
                });

                btnDrain.setOnAction(e -> {
                    ServerEntity s = getTableView().getItems().get(getIndex());
                    updateServerStatus(s, "DRAINING");
                });

                btnDelete.setOnAction(e -> {
                    ServerEntity s = getTableView().getItems().get(getIndex());
                    deleteServer(s);
                });
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                } else {
                    HBox actions = new HBox(6, btnActive, btnDrain, btnDelete);
                    actions.setAlignment(Pos.CENTER);
                    setGraphic(actions);
                }
            }
        });

        tableView.getColumns().addAll(colId, colName, colRegion, colCores, colRam, colStatus,
                colLiveLoad, colLiveQueue, colLiveHealth, colLiveThroughput, colAction);
        tableView.setItems(serverList);

        box.getChildren().add(tableView);
        return box;
    }

    private TitledPane createAddServerForm() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.setPadding(new Insets(10));

        tfName.setPromptText("e.g. Edge-Tokyo-01");
        for (Location loc : Location.values()) {
            cbRegion.getItems().add(loc.name());
        }
        cbRegion.setValue("MUMBAI");

        cbStatus.getItems().addAll("ACTIVE", "MAINTENANCE");
        cbStatus.setValue("ACTIVE");

        grid.add(new Label("Server Name:"), 0, 0);
        grid.add(tfName, 1, 0);

        grid.add(new Label("Cloud Region:"), 2, 0);
        grid.add(cbRegion, 3, 0);

        grid.add(new Label("CPU Cores:"), 0, 1);
        grid.add(tfCores, 1, 1);

        grid.add(new Label("RAM (GB):"), 2, 1);
        grid.add(tfRam, 3, 1);

        grid.add(new Label("Initial Status:"), 4, 0);
        grid.add(cbStatus, 5, 0);

        Button btnAdd = new Button("Register Node to Fleet (SQLite INSERT)");
        btnAdd.getStyleClass().add("button-success");
        btnAdd.setOnAction(e -> handleAddServer());

        grid.add(btnAdd, 4, 1, 2, 1);

        TitledPane pane = new TitledPane("REGISTER NEW SERVER NODE (SQLITE JDBC PERSISTENCE)", grid);
        pane.setExpanded(false);
        return pane;
    }

    private void handleAddServer() {
        String name = tfName.getText() != null ? tfName.getText().trim() : "";
        if (name.isEmpty()) {
            showAlert(Alert.AlertType.WARNING, "Input Validation Error", "Server name cannot be empty.");
            return;
        }

        int cores;
        try {
            cores = Integer.parseInt(tfCores.getText().trim());
            if (cores <= 0 || cores > 256) {
                showAlert(Alert.AlertType.WARNING, "Input Validation Error", "CPU cores must be between 1 and 256.");
                return;
            }
        } catch (NumberFormatException e) {
            showAlert(Alert.AlertType.WARNING, "Input Validation Error", "CPU cores must be a valid integer.");
            return;
        }

        double ram;
        try {
            ram = Double.parseDouble(tfRam.getText().trim());
            if (ram <= 0 || ram > 1024.0) {
                showAlert(Alert.AlertType.WARNING, "Input Validation Error", "RAM must be between 1.0 and 1024.0 GB.");
                return;
            }
        } catch (NumberFormatException e) {
            showAlert(Alert.AlertType.WARNING, "Input Validation Error", "RAM must be a valid numeric value.");
            return;
        }

        String region = cbRegion.getValue();
        String status = cbStatus.getValue();
        String id = "srv-" + System.currentTimeMillis() % 10000;

        ServerEntity newServer = new ServerEntity(id, name, region, 19.07, 72.87, cores, ram, status);
        try {
            serverDao.insert(newServer);
            loadServersFromDatabase();
            notifyFleetModified();
            tfName.clear();
            showAlert(Alert.AlertType.INFORMATION, "Success", "Server node successfully inserted into SQLite database!");
        } catch (SQLException e) {
            showAlert(Alert.AlertType.ERROR, "Database Error", "Failed to insert server: " + e.getMessage());
        }
    }

    private void updateServerStatus(ServerEntity s, String newStatus) {
        try {
            serverDao.updateStatus(s.getId(), newStatus);
            loadServersFromDatabase();
            notifyFleetModified();
        } catch (SQLException e) {
            showAlert(Alert.AlertType.ERROR, "Database Error", "Failed to update status: " + e.getMessage());
        }
    }

    private void deleteServer(ServerEntity s) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Are you sure you want to delete server " + s.getName() + " (" + s.getId() + ")?", ButtonType.YES, ButtonType.NO);
        confirm.showAndWait();
        if (confirm.getResult() == ButtonType.YES) {
            try {
                serverDao.delete(s.getId());
                loadServersFromDatabase();
                notifyFleetModified();
            } catch (SQLException e) {
                showAlert(Alert.AlertType.ERROR, "Database Error", "Failed to delete server: " + e.getMessage());
            }
        }
    }

    public void loadServersFromDatabase() {
        try {
            List<ServerEntity> list = serverDao.findAll();
            serverList.setAll(list);

            long activeCount = list.stream().filter(s -> "ACTIVE".equalsIgnoreCase(s.getStatus())).count();
            int total = list.size();
            operatingServersVal.setText(activeCount + " / " + total);
            operatingServersBar.setProgress(total > 0 ? (double) activeCount / total : 0.0);

            // Compute dynamic hardware telemetry
            double simulatedLoad = total > 0 ? ((double) activeCount / total) * 45.0 : 0.0;
            systemLoadVal.setText(String.format("%.1f%%", simulatedLoad));
            fanSpeedVal.setText(String.format("%,d RPM", 3200 + (int) (simulatedLoad * 35)));
            cpuTempVal.setText(String.format("%.1f C", 24.0 + (simulatedLoad * 0.35)));
        } catch (SQLException e) {
            showAlert(Alert.AlertType.ERROR, "Database Error", "Could not load servers from SQLite: " + e.getMessage());
        }
    }

    private void seedFleet() {
        try {
            serverDao.insert(new ServerEntity("srv-mum-01", "Edge-Mumbai-01", "MUMBAI", 19.07, 72.87, 8, 32.0, "ACTIVE"));
            serverDao.insert(new ServerEntity("srv-mum-02", "Core-Mumbai-02", "MUMBAI", 19.07, 72.87, 32, 128.0, "ACTIVE"));
            serverDao.insert(new ServerEntity("srv-fra-01", "Core-Frankfurt-01", "FRANKFURT", 50.11, 8.68, 16, 64.0, "ACTIVE"));
            serverDao.insert(new ServerEntity("srv-sin-01", "Edge-Singapore-01", "SINGAPORE", 1.35, 103.81, 16, 64.0, "ACTIVE"));
            serverDao.insert(new ServerEntity("srv-tok-01", "Edge-Tokyo-01", "TOKYO", 35.67, 139.65, 8, 32.0, "ACTIVE"));
            serverDao.insert(new ServerEntity("srv-usw-01", "Core-Oregon-01", "US_WEST", 45.83, -119.70, 64, 256.0, "ACTIVE"));
            loadServersFromDatabase();
            notifyFleetModified();
            showAlert(Alert.AlertType.INFORMATION, "Seeding Complete", "Multi-region fleet successfully seeded into SQLite database!");
        } catch (SQLException e) {
            // Some might already exist
            loadServersFromDatabase();
            notifyFleetModified();
        }
    }

    private void showAlert(Alert.AlertType type, String title, String msg) {
        Alert alert = new Alert(type, msg);
        alert.setTitle(title);
        alert.setHeaderText(null);
        if (getScene() != null && getScene().getWindow() != null) {
            alert.initOwner(getScene().getWindow());
        }
        alert.show();
    }

    private LiveTelemetrySnapshot.ServerHealth getHealthFor(String id) {
        if (id == null) return null;
        LiveTelemetrySnapshot.ServerHealth sh = liveServerHealthMap.get(id);
        if (sh != null) return sh;
        for (LiveTelemetrySnapshot.ServerHealth h : liveServerHealthMap.values()) {
            if (id.equalsIgnoreCase(h.id) || id.equalsIgnoreCase(h.name)) {
                return h;
            }
        }
        return null;
    }

    /**
     * Updates appliance hardware telemetry and real-time server health diagnostics
     * dynamically as live test packets flow through the cluster.
     */
    public void updateLiveTelemetry(LiveTelemetrySnapshot snapshot) {
        if (snapshot == null) return;

        liveServerHealthMap.clear();
        for (LiveTelemetrySnapshot.ServerHealth sh : snapshot.serverHealths) {
            liveServerHealthMap.put(sh.id, sh);
            liveServerHealthMap.put(sh.name, sh);
        }

        operatingServersVal.setText(snapshot.activeServers + " / " + snapshot.totalServers);
        operatingServersBar.setProgress(snapshot.totalServers > 0 ? (double) snapshot.activeServers / snapshot.totalServers : 0.0);
        systemLoadVal.setText(String.format("%.1f%%", snapshot.avgCpuPercent));
        fanSpeedVal.setText(String.format("%,d RPM", snapshot.fanRpm));
        cpuTempVal.setText(String.format("%.1f C", snapshot.chassisTempC));

        updateEthernetLeds(snapshot);
        tableView.refresh();
    }

    /**
     * Resets hardware gauges when live simulation is stopped.
     */
    public void onLiveStopped() {
        liveServerHealthMap.clear();
        systemLoadVal.setText("< 1%");
        fanSpeedVal.setText("3,200 RPM");
        cpuTempVal.setText("24.8 C");
        resetEthernetLeds();
        tableView.refresh();
    }

    private void updateEthernetLeds(LiveTelemetrySnapshot snapshot) {
        List<LiveTelemetrySnapshot.ServerHealth> servers = snapshot.serverHealths;
        for (int p = 0; p < 8; p++) {
            Label led = portLeds[p];
            if (led == null) continue;
            if (p < servers.size()) {
                LiveTelemetrySnapshot.ServerHealth sh = servers.get(p);
                if (sh.totalDropped > 0 || "CRITICAL".equalsIgnoreCase(sh.liveHealth)) {
                    led.setStyle("-fx-background-color: #ef4444; -fx-text-fill: #ffffff; -fx-font-size: 9px; -fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #b91c1c; -fx-border-width: 1;");
                } else if (sh.currentQueueDepth > 0 || "STRESSED".equalsIgnoreCase(sh.liveHealth)) {
                    led.setStyle("-fx-background-color: #f59e0b; -fx-text-fill: #ffffff; -fx-font-size: 9px; -fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #d97706; -fx-border-width: 1;");
                } else if ("ACTIVE".equalsIgnoreCase(sh.configuredStatus)) {
                    led.setStyle("-fx-background-color: #22c55e; -fx-text-fill: #ffffff; -fx-font-size: 9px; -fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #15803d; -fx-border-width: 1;");
                } else {
                    led.setStyle("-fx-background-color: #14532d; -fx-text-fill: #86efac; -fx-font-size: 9px; -fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #166534; -fx-border-width: 1;");
                }
            } else {
                led.setStyle("-fx-background-color: #1e293b; -fx-text-fill: #64748b; -fx-font-size: 9px; -fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #334155; -fx-border-width: 1;");
            }
        }
    }

    private void resetEthernetLeds() {
        for (int p = 0; p < 8; p++) {
            Label led = portLeds[p];
            if (led != null) {
                led.setStyle("-fx-background-color: #14532d; -fx-text-fill: #86efac; -fx-font-size: 9px; -fx-font-weight: bold; -fx-padding: 3 5 3 5; -fx-background-radius: 2; -fx-border-color: #166534; -fx-border-width: 1;");
            }
        }
    }
}
