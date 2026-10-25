package submission.gui;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;
import submission.*;
import submission.db.*;

import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Benchmark Arena: Conducts rigorous comparative evaluation across SOTA and traditional algorithms.
 * Runs simulations in background worker threads (javafx.concurrent.Task), updating live progress
 * and saving all telemetry to SQLite using atomic transactions (Unit 4 & Unit 5).
 */
public class BenchmarkArenaView extends BorderPane {

    private final BenchmarkRunDAO runDao = new BenchmarkRunDAOImpl(DatabaseManager.getInstance());
    private final ServerDAO serverDao = new ServerDAOImpl(DatabaseManager.getInstance());

    private final TableView<BenchmarkRunEntity> runsTable = new TableView<>();
    private final ObservableList<BenchmarkRunEntity> runsList = FXCollections.observableArrayList();

    // Benchmark Controls
    private final CheckBox cbRr = new CheckBox("Round Robin");
    private final CheckBox cbWrr = new CheckBox("Weighted RR");
    private final CheckBox cbLc = new CheckBox("Least Connections");
    private final CheckBox cbGeo = new CheckBox("Geo-Proximity");
    private final CheckBox cbP2c = new CheckBox("P2C with Peak EWMA (SOTA)");
    private final CheckBox cbHpx = new CheckBox("HPX Adaptive Work-Stealing (SOTA)");
    private final CheckBox cbPlgo = new CheckBox("Predictive Latency Gradient PLGO (SOTA)");

    private final TextField tfRequestCount = new TextField("5000");
    private final ComboBox<String> cbWorkload = new ComboBox<>();
    private final ProgressBar progressBar = new ProgressBar(0.0);
    private final Label lblStatus = new Label("Ready to benchmark.");

    private Runnable onBenchmarkCompletedCallback;

    public void setOnBenchmarkCompleted(Runnable callback) {
        this.onBenchmarkCompletedCallback = callback;
    }

    public BenchmarkArenaView() {
        setPadding(new Insets(12));
        setStyle("-fx-background-color: #e9edf2;");

        setTop(createControlPanel());
        setCenter(createHistoricalRunsTable());

        loadRunsFromDatabase();
    }

    private VBox createControlPanel() {
        VBox box = new VBox(8);
        box.setPadding(new Insets(0, 0, 8, 0));

        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-background-color: #dce7f0; -fx-border-color: #b8cddc; -fx-border-width: 0 0 1 0; -fx-padding: 6 12 6 12;");

        Label title = new Label("ALGORITHM BENCHMARK & VERIFICATION ARENA");
        title.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 13px; -fx-text-fill: #005a9c; -fx-font-weight: bold;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnRefresh = new Button("Refresh Runs from DB");
        btnRefresh.setOnAction(e -> loadRunsFromDatabase());

        header.getChildren().addAll(title, spacer, btnRefresh);

        // Algorithm Selection & Parameters Box
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        grid.setStyle("-fx-background-color: #ffffff; -fx-border-color: #005a9c; -fx-border-width: 1;");

        // Select SOTA & Geo by default
        cbP2c.setSelected(true);
        cbHpx.setSelected(true);
        cbPlgo.setSelected(true);
        cbGeo.setSelected(true);
        cbLc.setSelected(true);
        cbWrr.setSelected(false);
        cbRr.setSelected(false);

        VBox algosCol1 = new VBox(6, cbP2c, cbHpx, cbPlgo);
        VBox algosCol2 = new VBox(6, cbGeo, cbLc, cbWrr, cbRr);

        grid.add(new Label("Select Algorithms:"), 0, 0);
        grid.add(algosCol1, 1, 0);
        grid.add(algosCol2, 2, 0);

        cbWorkload.getItems().addAll(
                "Authoritative Enterprise Mix (4,000 r/s, 13.135 RC-MC Canonical)",
                "Standard Web Mix (1,000 r/s, 64MB RAM, 14 RC-MC)",
                "High-Concurrency Burst (3,500 r/s, 128MB RAM, 25 RC-MC)",
                "Hardware Saturation Stress (8,000 r/s, 512MB RAM, 50 RC-MC)",
                "Heavy AI / LLM Inference (1,500 r/s, 4,096MB RAM, 250 RC-MC)",
                "Heterogeneous Chaos (Variable 32MB - 8GB RAM)"
        );
        cbWorkload.setValue("Authoritative Enterprise Mix (4,000 r/s, 13.135 RC-MC Canonical)");

        VBox paramBox = new VBox(8);

        HBox presetBox = new HBox(3);
        presetBox.setAlignment(Pos.CENTER_LEFT);
        String[] pillLabels = {"1k", "10k", "50k", "100k", "500k", "1M"};
        String[] pillValues = {"1000", "10000", "50000", "100000", "500000", "1000000"};
        for (int i = 0; i < pillLabels.length; i++) {
            final String val = pillValues[i];
            Button pill = new Button(pillLabels[i]);
            pill.getStyleClass().add("preset-pill");
            pill.setOnAction(e -> tfRequestCount.setText(val));
            presetBox.getChildren().add(pill);
        }

        tfRequestCount.setPrefWidth(75);
        HBox rowReq = new HBox(6, new Label("Requests:"), tfRequestCount, presetBox);
        rowReq.setAlignment(Pos.CENTER_LEFT);
        HBox rowWork = new HBox(8, new Label("Profile:"), cbWorkload);
        rowWork.setAlignment(Pos.CENTER_LEFT);
        paramBox.getChildren().addAll(rowReq, rowWork);

        grid.add(new Label("Parameters:"), 3, 0);
        grid.add(paramBox, 4, 0);

        Button btnRun = new Button("Execute Multi-Algorithm Benchmark");
        btnRun.getStyleClass().add("button-primary");
        btnRun.setStyle("-fx-font-size: 13px; -fx-padding: 8 18 8 18;");
        btnRun.setOnAction(e -> executeBenchmark());

        VBox actionBox = new VBox(8, btnRun, progressBar, lblStatus);
        progressBar.setPrefWidth(220);
        grid.add(actionBox, 5, 0);

        box.getChildren().addAll(header, grid);
        return box;
    }

    private VBox createHistoricalRunsTable() {
        VBox box = new VBox(8);
        VBox.setVgrow(runsTable, Priority.ALWAYS);

        TableColumn<BenchmarkRunEntity, String> colId = new TableColumn<>("Run ID");
        colId.setCellValueFactory(new PropertyValueFactory<>("id"));
        colId.setPrefWidth(100);

        TableColumn<BenchmarkRunEntity, String> colTime = new TableColumn<>("Timestamp");
        colTime.setPrefWidth(140);
        colTime.setCellValueFactory(cell -> {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            return new javafx.beans.property.SimpleStringProperty(sdf.format(new Date(cell.getValue().getTimestamp())));
        });

        TableColumn<BenchmarkRunEntity, String> colAlgo = new TableColumn<>("Algorithm");
        colAlgo.setCellValueFactory(new PropertyValueFactory<>("algorithmName"));
        colAlgo.setPrefWidth(190);

        TableColumn<BenchmarkRunEntity, Integer> colTotal = new TableColumn<>("Total Req");
        colTotal.setCellValueFactory(new PropertyValueFactory<>("totalRequests"));
        colTotal.setPrefWidth(85);

        TableColumn<BenchmarkRunEntity, Integer> colCompleted = new TableColumn<>("Completed");
        colCompleted.setCellValueFactory(new PropertyValueFactory<>("completedRequests"));
        colCompleted.setPrefWidth(85);

        TableColumn<BenchmarkRunEntity, Integer> colDropped = new TableColumn<>("Dropped");
        colDropped.setCellValueFactory(new PropertyValueFactory<>("droppedRequests"));
        colDropped.setPrefWidth(75);

        TableColumn<BenchmarkRunEntity, Double> colThroughput = new TableColumn<>("Throughput (req/s)");
        colThroughput.setCellValueFactory(new PropertyValueFactory<>("throughputRps"));
        colThroughput.setPrefWidth(130);

        TableColumn<BenchmarkRunEntity, Double> colP50 = new TableColumn<>("P50 (ms)");
        colP50.setCellValueFactory(new PropertyValueFactory<>("p50LatencyMs"));
        colP50.setPrefWidth(80);

        TableColumn<BenchmarkRunEntity, Double> colP99 = new TableColumn<>("P99 (ms)");
        colP99.setCellValueFactory(new PropertyValueFactory<>("p99LatencyMs"));
        colP99.setPrefWidth(80);

        TableColumn<BenchmarkRunEntity, Double> colCpu = new TableColumn<>("Avg CPU (%)");
        colCpu.setCellValueFactory(new PropertyValueFactory<>("avgCpuUtil"));
        colCpu.setPrefWidth(95);

        TableColumn<BenchmarkRunEntity, Void> colActions = new TableColumn<>("Transactions");
        colActions.setPrefWidth(150);
        colActions.setCellFactory(col -> new TableCell<>() {
            private final Button btnLogs = new Button("View Logs");

            {
                btnLogs.setStyle("-fx-font-size: 10px; -fx-padding: 3 6 3 6;");
                btnLogs.setOnAction(e -> {
                    BenchmarkRunEntity run = getTableView().getItems().get(getIndex());
                    showTransactionalLogsModal(run);
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                } else {
                    setGraphic(btnLogs);
                    setAlignment(Pos.CENTER);
                }
            }
        });

        runsTable.getColumns().addAll(colId, colTime, colAlgo, colTotal, colCompleted, colDropped, colThroughput, colP50, colP99, colCpu, colActions);
        runsTable.setItems(runsList);

        box.getChildren().add(runsTable);
        return box;
    }

    private void executeBenchmark() {
        int reqCount;
        try {
            reqCount = Integer.parseInt(tfRequestCount.getText().trim());
            if (reqCount < 10 || reqCount > 1_000_000) {
                showAlert(Alert.AlertType.WARNING, "Invalid Parameter", "Request count must be between 10 and 1,000,000.");
                return;
            }
        } catch (NumberFormatException e) {
            showAlert(Alert.AlertType.WARNING, "Invalid Parameter", "Request count must be an integer.");
            return;
        }

        List<LoadBalancingAlgorithm> selectedAlgos = new ArrayList<>();
        if (cbP2c.isSelected()) selectedAlgos.add(new PeakEwmaP2CAlgorithm("P2C with Peak EWMA", 0.3, new Random(42)));
        if (cbHpx.isSelected()) selectedAlgos.add(new HpxAdaptiveStealingAlgorithm("HPX Adaptive Work-Stealing", 2.0));
        if (cbPlgo.isSelected()) selectedAlgos.add(new PredictiveLatencyGradientAlgorithm("Predictive Latency Gradient (PLGO)"));
        if (cbGeo.isSelected()) selectedAlgos.add(new GeoProximityAlgorithm());
        if (cbLc.isSelected()) selectedAlgos.add(new LeastConnectionsAlgorithm());
        if (cbWrr.isSelected()) selectedAlgos.add(new WeightedRoundRobinAlgorithm());
        if (cbRr.isSelected()) selectedAlgos.add(new RoundRobinAlgorithm());

        if (selectedAlgos.isEmpty()) {
            showAlert(Alert.AlertType.WARNING, "Selection Required", "Please select at least one algorithm to benchmark.");
            return;
        }

        // Run simulation in background Task (Unit 5 Event-driven / Concurrency model)
        Task<List<BenchmarkRunEntity>> task = new Task<>() {
            @Override
            protected List<BenchmarkRunEntity> call() throws Exception {
                List<BenchmarkRunEntity> results = new ArrayList<>();
                int totalSteps = selectedAlgos.size();

                for (int i = 0; i < selectedAlgos.size(); i++) {
                    LoadBalancingAlgorithm algo = selectedAlgos.get(i);
                    updateMessage("Running " + algo.getName() + "...");
                    updateProgress(i, totalSteps);

                    // Build standard multi-region AWS fleet with physical cores and SMT profiles
                    Server.resetIdCounter();
                    Request.resetIdCounter();
                    algo.reset();

                    ArrayList<Server> fleet = new ArrayList<>();
                    fleet.add(new Server("Edge-Mumbai-01", Location.MUMBAI, AwsInstanceType.C6I_4XLARGE.toSpecs(), 2500));
                    fleet.add(new Server("Core-Mumbai-02", Location.MUMBAI, AwsInstanceType.C6I_16XLARGE.toSpecs(), 10000));
                    fleet.add(new Server("EU-Frankfurt-01", Location.FRANKFURT, AwsInstanceType.C6I_8XLARGE.toSpecs(), 5000));
                    fleet.add(new Server("APAC-Singapore-01", Location.SINGAPORE, AwsInstanceType.C6I_4XLARGE.toSpecs(), 5000));

                    String wName = cbWorkload.getValue();
                    ArrayList<Request> reqs;

                    if (wName != null && wName.contains("Authoritative")) {
                        Map<Location, Double> geoDist = Map.of(Location.MUMBAI, 0.50, Location.FRANKFURT, 0.25, Location.SINGAPORE, 0.25);
                        reqs = WorkloadTrace.generateOpenTrace(reqCount, 4000.0, WorkloadTrace.CANONICAL_MEASURED_MIX, geoDist, 42L);
                    } else {
                        double arrivalRate = 1000.0;
                        double baseRam = 64.0;
                        double baseComplexity = 14.0;
                        if (wName != null) {
                            if (wName.contains("3,500")) {
                                arrivalRate = 3500.0;
                                baseRam = 128.0;
                                baseComplexity = 25.0;
                            } else if (wName.contains("8,000")) {
                                arrivalRate = 8000.0;
                                baseRam = 512.0;
                                baseComplexity = 50.0;
                            } else if (wName.contains("AI")) {
                                arrivalRate = 1500.0;
                                baseRam = 4096.0;
                                baseComplexity = 250.0;
                            } else if (wName.contains("Chaos")) {
                                arrivalRate = 4500.0;
                            }
                        }

                        // Generate requests
                        Random rng = new Random(42);
                        reqs = new ArrayList<>(reqCount);
                        double clock = 0.0;
                        for (int r = 1; r <= reqCount; r++) {
                            clock += (1.0 / arrivalRate);
                            double ram, complexity;
                            if (wName != null && wName.contains("Chaos")) {
                                boolean isHeavy = rng.nextDouble() < 0.25;
                                ram = isHeavy ? (4096.0 + rng.nextDouble() * 4096.0) : (32.0 + rng.nextDouble() * 256.0);
                                complexity = isHeavy ? (50.0 + rng.nextDouble() * 100.0) : (5.0 + rng.nextDouble() * 20.0);
                            } else {
                                ram = baseRam * (0.8 + rng.nextDouble() * 0.4);
                                complexity = baseComplexity * (0.8 + rng.nextDouble() * 0.4);
                            }
                            Location clientLoc = (r % 3 == 0) ? Location.FRANKFURT : Location.MUMBAI;
                            Work work = new Work(ram, complexity);
                            reqs.add(new Request("Req-" + r, work, new Time(clock), clientLoc));
                        }
                    }

                    // Run discrete event simulation with realistic cloud reliability policy and calibrated WAN RTT
                    LoadBalancer lb = new LoadBalancer(fleet, algo);
                    lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
                    Simulation sim = new Simulation(lb, reqs, ReliabilityPolicy.standard());
                    sim.setPrintReportOnEnd(false);
                    sim.run();
                    SimulationStats stats = sim.getStats();

                    // Create benchmark entity
                    String runId = "run-" + UUID.randomUUID().toString().substring(0, 8);
                    BenchmarkRunEntity runEntity = BenchmarkRunEntity.fromStats(runId, algo.getName(), stats);

                    // Generate request telemetry logs for atomic transaction
                    List<RequestLogEntity> logs = new ArrayList<>();
                    int targetSamples = Math.min(60, reqs.size());
                    double stride = (double) reqs.size() / targetSamples;
                    for (int sIdx = 0; sIdx < targetSamples; sIdx++) {
                        int s = Math.min(reqs.size() - 1, (int) (sIdx * stride));
                        Request r = reqs.get(s);
                        String srvName = (r.assignedServerId > 0 && r.assignedServerId <= fleet.size())
                                ? fleet.get(r.assignedServerId - 1).name : "node-" + r.assignedServerId;
                        logs.add(new RequestLogEntity(
                                runId,
                                r.query,
                                srvName,
                                r.getTotalLatency() * 1000.0,
                                r.status != null ? r.status.name() : "UNKNOWN",
                                1024
                        ));
                    }

                    // Save atomically via Unit 4 Transaction Management
                    runDao.saveRunWithLogsTransaction(runEntity, logs);
                    results.add(runEntity);
                }

                updateProgress(totalSteps, totalSteps);
                updateMessage("Benchmark completed successfully.");
                return results;
            }
        };

        progressBar.progressProperty().bind(task.progressProperty());
        lblStatus.textProperty().bind(task.messageProperty());

        task.setOnSucceeded(e -> {
            progressBar.progressProperty().unbind();
            lblStatus.textProperty().unbind();
            progressBar.setProgress(1.0);
            lblStatus.setText("All algorithms benchmarked and committed to SQLite.");
            loadRunsFromDatabase();
            if (onBenchmarkCompletedCallback != null) {
                onBenchmarkCompletedCallback.run();
            }
            showAlert(Alert.AlertType.INFORMATION, "Benchmark Completed",
                    "Simulated " + reqCount + " requests across " + selectedAlgos.size() + " algorithms.\nResults committed to SQLite benchmark_runs & request_logs.");
        });

        task.setOnFailed(e -> {
            progressBar.progressProperty().unbind();
            lblStatus.textProperty().unbind();
            progressBar.setProgress(0.0);
            lblStatus.setText("Benchmark failed: " + task.getException().getMessage());
            showAlert(Alert.AlertType.ERROR, "Benchmark Error", task.getException().getMessage());
        });

        Thread th = new Thread(task);
        th.setDaemon(true);
        th.start();
    }

    private void showTransactionalLogsModal(BenchmarkRunEntity run) {
        Stage modal = new Stage();
        modal.initModality(Modality.APPLICATION_MODAL);
        modal.setTitle("Transactional Request Logs: " + run.getId() + " [" + run.getAlgorithmName() + "]");

        VBox root = new VBox(10);
        root.setPadding(new Insets(12));
        root.setStyle("-fx-background-color: #e9edf2;");

        Label header = new Label("Logged Requests (SQLite request_logs Table - Committed via Transaction)");
        header.setStyle("-fx-font-family: Arial, sans-serif; -fx-font-size: 13px; -fx-text-fill: #005a9c; -fx-font-weight: bold;");

        TableView<RequestLogEntity> logTable = new TableView<>();

        TableColumn<RequestLogEntity, Long> colId = new TableColumn<>("Log ID");
        colId.setCellValueFactory(new PropertyValueFactory<>("id"));
        colId.setPrefWidth(70);

        TableColumn<RequestLogEntity, String> colReqId = new TableColumn<>("Request ID");
        colReqId.setCellValueFactory(new PropertyValueFactory<>("requestId"));
        colReqId.setPrefWidth(100);

        TableColumn<RequestLogEntity, String> colServer = new TableColumn<>("Server Node");
        colServer.setCellValueFactory(new PropertyValueFactory<>("serverId"));
        colServer.setPrefWidth(140);

        TableColumn<RequestLogEntity, Double> colLatency = new TableColumn<>("Total Latency (ms)");
        colLatency.setCellValueFactory(new PropertyValueFactory<>("latencyMs"));
        colLatency.setPrefWidth(130);

        TableColumn<RequestLogEntity, String> colStatus = new TableColumn<>("Status");
        colStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
        colStatus.setPrefWidth(120);

        logTable.getColumns().addAll(colId, colReqId, colServer, colLatency, colStatus);

        try {
            List<RequestLogEntity> logs = runDao.findLogsByRunId(run.getId());
            logTable.setItems(FXCollections.observableArrayList(logs));
        } catch (SQLException e) {
            showAlert(Alert.AlertType.ERROR, "Database Error", "Failed to load logs: " + e.getMessage());
        }

        Button btnClose = new Button("Close");
        btnClose.setOnAction(e -> modal.close());

        root.getChildren().addAll(header, logTable, btnClose);
        Scene scene = new Scene(root, 650, 420);
        scene.getStylesheets().add(getClass().getResource("scientific_theme.css").toExternalForm());
        modal.setScene(scene);
        modal.show();
    }

    public void loadRunsFromDatabase() {
        try {
            List<BenchmarkRunEntity> runs = runDao.findAll();
            runsList.setAll(runs);
        } catch (SQLException e) {
            showAlert(Alert.AlertType.ERROR, "Database Error", "Could not load runs: " + e.getMessage());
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
}
