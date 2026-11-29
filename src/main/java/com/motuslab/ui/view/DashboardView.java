package com.motuslab.ui.view;

import com.motuslab.exception.MotusLabException;
import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentParameter;
import com.motuslab.model.RunParameterSnapshot;
import com.motuslab.model.RunSample;
import com.motuslab.model.RunStatusHistory;
import com.motuslab.model.SimulationRun;
import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.service.CsvExportService;
import com.motuslab.service.ExperimentMemberService;
import com.motuslab.service.ExperimentService;
import com.motuslab.service.SimulationRunService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.component.ActivityBar;
import com.motuslab.ui.component.BottomDrawer;
import com.motuslab.ui.component.ExperimentDetailPane;
import com.motuslab.ui.component.ExplorerPane;
import com.motuslab.ui.component.PlaybackPane;
import com.motuslab.ui.component.RightToolBar;
import com.motuslab.ui.component.RunResultPane;
import com.motuslab.ui.component.StatusBar;
import com.motuslab.ui.dialog.EditExperimentDialog;
import com.motuslab.ui.dialog.NewExperimentDialog;
import com.motuslab.ui.dialog.ProfileAdminDialog;
import com.motuslab.ui.dialog.ShareExperimentDialog;
import javafx.collections.ListChangeListener;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Alert;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.feather.Feather;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DashboardView extends BorderPane {

    private final User currentUser;
    private final ExperimentService experimentService;
    private final SimulationRunService simulationRunService;
    private final ExperimentMemberService memberService;
    private final AdminService adminService = new AdminService();
    private final Runnable onLogout;

    private final ActivityBar activityBar;
    private final RightToolBar rightToolBar;
    private final ExplorerPane explorerPane;
    private final BottomDrawer bottomDrawer;
    private final StatusBar statusBar;

    private final SplitPane mainSplitPane = new SplitPane();
    private final SplitPane centerSplitPane = new SplitPane();
    private final StackPane editorStack = new StackPane();
    private final TabPane workspaceTabs = new TabPane();

    private final OverviewView overviewView;
    private final ComparisonView comparisonView;
    private final ExperimentDetailPane detailPane;
    private final RunResultPane runResultPane;
    private final PlaybackPane playbackPane = new PlaybackPane();

    private Tab detailTab;

    private boolean explorerVisible = true;
    private double lastExplorerDivider = 0.20;

    private boolean drawerVisible = false;
    private double lastDrawerDivider = 0.72;

    private List<Experiment> cachedExperiments = List.of();
    private final Map<Integer, Map<Integer, String>> parameterDrafts = new HashMap<>();
    private Experiment selectedExperiment;
    private boolean workspaceLoaded;

    public DashboardView(
            User currentUser,
            ExperimentService experimentService,
            SimulationRunService simulationRunService,
            ExperimentMemberService memberService,
            Runnable onLogout
    ) {
        this.currentUser = currentUser;
        this.experimentService = experimentService;
        this.simulationRunService = simulationRunService;
        this.memberService = memberService;
        this.onLogout = onLogout;

        getStyleClass().add("ml-workbench-root");

        this.activityBar = new ActivityBar(this::handleActivitySelect);
        this.rightToolBar = new RightToolBar(this::toggleInspector);
        this.bottomDrawer = new BottomDrawer(this::toggleBottomDrawer);
        this.statusBar = new StatusBar();

        this.explorerPane = new ExplorerPane(currentUser, new ExplorerPane.Actions(
                this::handleNewExperiment,
                this::refreshExperiments,
                this::openExperimentWorkspace,
                this::handleEditExperiment,
                this::handleShareExperiment,
                this::handleToggleArchive,
                this::handleDeleteExperiment
        ));

        this.overviewView = new OverviewView(
                currentUser,
                this::handleNewExperiment,
                this::openDefaultComparison,
                this::openExperimentWorkspace
        );
        this.overviewView.getStyleClass().add("ml-island");

        this.comparisonView = new ComparisonView(simulationRunService);

        this.runResultPane = new RunResultPane(
                simulationRunService,
                new CsvExportService(),
                this::showFeedback,
                selectRunId -> {
                    if (selectedExperiment != null) {
                        loadRuns(selectedExperiment.getId(), selectRunId);
                    }
                }
        );

        ExperimentDetailPane.Actions actions = new ExperimentDetailPane.Actions(
                this::handleRunSimulation,
                this::handleSaveParameters,
                () -> handleEditExperiment(selectedExperiment),
                () -> handleShareExperiment(selectedExperiment),
                archive -> handleToggleArchive(selectedExperiment, archive),
                () -> handleDeleteExperiment(selectedExperiment),
                () -> comparisonView.setExperiments(cachedExperiments, selectedExperiment),
                this::handleRunSelected,
                this::toggleInspector
        );
        this.detailPane = new ExperimentDetailPane(runResultPane, playbackPane, comparisonView, actions);

        workspaceTabs.getStyleClass().add("ml-workbench-tabs");
        workspaceTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.ALL_TABS);
        workspaceTabs.getTabs().addListener((ListChangeListener<Tab>) change -> syncEmptyState());

        editorStack.getChildren().setAll(overviewView, workspaceTabs);
        syncEmptyState();

        centerSplitPane.setOrientation(Orientation.VERTICAL);
        centerSplitPane.getStyleClass().add("ml-workbench-split");
        centerSplitPane.getItems().add(editorStack);
        SplitPane.setResizableWithParent(bottomDrawer, false);

        SplitPane.setResizableWithParent(explorerPane, false);
        mainSplitPane.getStyleClass().add("ml-workbench-split");
        mainSplitPane.getItems().addAll(explorerPane, centerSplitPane);
        mainSplitPane.setDividerPositions(lastExplorerDivider);
        BorderPane.setMargin(mainSplitPane, new Insets(8, 0, 8, 0));

        setLeft(activityBar);
        setCenter(mainSplitPane);
        setRight(rightToolBar);
        setBottom(statusBar);

        activityBar.setExplorerOpen(true);
        activityBar.setDrawerOpen(false);
        rightToolBar.setInspectorOpen(true);

        refreshExperiments();
        statusBar.setContext("Hazır", cachedExperiments.size() + " deney");

        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                newScene.addEventFilter(KeyEvent.KEY_PRESSED, this::handleShortcut);
            }
        });
    }

    public void openProfileDialog() {
        ProfileAdminDialog.show(currentUser, adminService, onLogout);
    }

    public void openSettingsDialog() {
        Alert info = new Alert(Alert.AlertType.INFORMATION);
        info.setTitle("Ayarlar");
        info.setHeaderText("Uygulama Ayarları");
        info.setContentText("Tema (Açık / Koyu mod) ve çalışma alanı tercihleri sonraki sürümde eklenecektir.");
        UiHelper.styleDialog(info);
        info.showAndWait();
    }

    private void syncEmptyState() {
        boolean hasTabs = !workspaceTabs.getTabs().isEmpty();
        workspaceTabs.setVisible(hasTabs);
        workspaceTabs.setManaged(hasTabs);
        overviewView.setVisible(!hasTabs);
        overviewView.setManaged(!hasTabs);
        if (!hasTabs) {
            statusBar.setContext("Hazır", cachedExperiments.size() + " deney");
        }
    }

    private void handleActivitySelect(ActivityBar.Item item) {
        switch (item) {
            case EXPLORER -> toggleExplorer();
            case DRAWER -> toggleBottomDrawer();
        }
    }

    private void toggleExplorer() {
        if (explorerVisible) {
            double[] positions = mainSplitPane.getDividerPositions();
            if (positions.length > 0) {
                lastExplorerDivider = positions[0];
            }
            mainSplitPane.getItems().remove(explorerPane);
            explorerVisible = false;
        } else {
            mainSplitPane.getItems().addFirst(explorerPane);
            mainSplitPane.setDividerPositions(lastExplorerDivider);
            explorerVisible = true;
        }
        activityBar.setExplorerOpen(explorerVisible);
    }

    private void toggleInspector() {
        boolean open = detailPane.toggleInspector();
        rightToolBar.setInspectorOpen(open);
    }

    private void toggleBottomDrawer() {
        if (drawerVisible) {
            double[] positions = centerSplitPane.getDividerPositions();
            if (positions.length > 0) {
                lastDrawerDivider = positions[0];
            }
            centerSplitPane.getItems().remove(bottomDrawer);
            drawerVisible = false;
        } else {
            centerSplitPane.getItems().add(bottomDrawer);
            centerSplitPane.setDividerPositions(lastDrawerDivider);
            drawerVisible = true;
        }
        activityBar.setDrawerOpen(drawerVisible);
    }

    private void openExperimentWorkspace(Experiment experiment) {
        if (experiment == null) {
            return;
        }
        boolean alreadySelected = selectedExperiment != null
                && selectedExperiment.getId() == experiment.getId()
                && detailTab != null
                && workspaceTabs.getTabs().contains(detailTab);

        if (alreadySelected && workspaceLoaded) {
            workspaceTabs.getSelectionModel().select(detailTab);
            return;
        }

        rememberParameterDraft();
        this.selectedExperiment = experiment;
        renderSelectedExperiment();

        if (detailTab != null && workspaceTabs.getTabs().contains(detailTab)) {
            detailTab.setText(experiment.getTitle());
            workspaceTabs.getSelectionModel().select(detailTab);
        } else {
            detailTab = new Tab(experiment.getTitle(), detailPane);
            detailTab.setGraphic(UiHelper.icon(Feather.SLIDERS, 13));
            detailTab.setClosable(true);
            detailTab.setOnClosed(e -> closeExperimentWorkspace());
            workspaceTabs.getTabs().add(detailTab);
            workspaceTabs.getSelectionModel().select(detailTab);
        }
    }

    private void rememberParameterDraft() {
        if (selectedExperiment != null) {
            Map<Integer, String> draft = detailPane.getParameterDraft();
            if (!draft.isEmpty()) {
                parameterDrafts.put(selectedExperiment.getId(), draft);
            }
        }
    }

    private void closeExperimentWorkspace() {
        rememberParameterDraft();
        detailTab = null;
        selectedExperiment = null;
        workspaceLoaded = false;
        detailPane.setRuns(List.of(), null);
        detailPane.renderEmpty();
    }

    private void handleRunSelected(SimulationRun run) {
        if (selectedExperiment == null || run == null) {
            runResultPane.render(selectedExperiment, null, List.of());
            bottomDrawer.clear();
            playbackPane.load(null, null, List.of());
            if (selectedExperiment != null) {
                statusBar.setContext(selectedExperiment.getSimulationTypeCode(), selectedExperiment.getTitle());
            }
            return;
        }

        List<RunSample> samples = List.of();
        List<RunParameterSnapshot> snapshots = List.of();
        List<RunStatusHistory> history = List.of();

        try {
            snapshots = simulationRunService.getSnapshotsByRun(run.getId());
            history = simulationRunService.getStatusHistoryByRun(run.getId());
            if ("COMPLETED".equals(run.getStatus())) {
                samples = simulationRunService.getSamplesByRun(run.getId());
                statusBar.setContext(
                        selectedExperiment.getSimulationTypeCode(),
                        selectedExperiment.getTitle() + " · " + run.getDisplayName() + " · " + samples.size() + " örnek"
                );
            } else {
                statusBar.setContext(
                        selectedExperiment.getSimulationTypeCode(),
                        selectedExperiment.getTitle() + " · " + run.getDisplayName() + " (" + run.getStatus() + ")"
                );
            }
        } catch (MotusLabException ex) {
            detailPane.showFeedback("Çalıştırma verileri yüklenemedi: " + ex.getMessage(), true);
        }

        runResultPane.render(selectedExperiment, run, samples);
        bottomDrawer.setRunData(samples, snapshots, history);
        playbackPane.load(selectedExperiment, run, samples);
    }

    private void renderSelectedExperiment() {
        workspaceLoaded = false;
        detailPane.setRuns(List.of(), null);

        String permission;
        try {
            permission = memberService.getEffectivePermission(selectedExperiment);
        } catch (MotusLabException ex) {
            permission = "VIEW";
        }

        int experimentId = selectedExperiment.getId();
        List<ExperimentParameter> params;
        try {
            params = experimentService.getExperimentParameters(experimentId);
        } catch (MotusLabException ex) {
            detailPane.renderExperiment(selectedExperiment, permission, List.of());
            detailPane.showFeedback(ex.getMessage(), true);
            return;
        }

        detailPane.renderExperiment(selectedExperiment, permission, params);
        if (!params.isEmpty() && !selectedExperiment.isArchived()
                && ("OWNER".equals(permission) || "EDIT".equals(permission))) {
            Map<Integer, String> draft = parameterDrafts.remove(experimentId);
            if (draft != null) {
                detailPane.restoreParameterDraft(draft);
            }
        }
        workspaceLoaded = loadRuns(experimentId, null);
    }

    private void refreshExperiments() {
        try {
            cachedExperiments = experimentService.getMyExperiments();
            explorerPane.setExperiments(cachedExperiments);
            overviewView.setExperiments(cachedExperiments);
        } catch (MotusLabException ex) {
            UiHelper.showError("Deneyler yüklenemedi", ex.getMessage());
        }
    }

    private void handleNewExperiment() {
        NewExperimentDialog.show(experimentService).ifPresent(created -> {
            refreshExperiments();
            openExperimentWorkspace(created);
        });
    }

    private boolean loadRuns(int experimentId, Integer selectRunId) {
        try {
            List<SimulationRun> runs = simulationRunService.getRunsByExperiment(experimentId);
            detailPane.setRuns(runs, selectRunId);
            return true;
        } catch (MotusLabException ex) {
            detailPane.setRuns(List.of(), null);
            detailPane.showFeedback(ex.getMessage(), true);
            return false;
        }
    }

    private void handleRunSimulation(boolean canEdit) {
        if (selectedExperiment == null) {
            return;
        }
        if (canEdit && !saveParametersSilently()) {
            return;
        }

        int targetExperimentId = selectedExperiment.getId();
        long startNs = System.nanoTime();

        detailPane.setRunningState(true);
        detailPane.clearFeedback();
        statusBar.setContext(selectedExperiment.getSimulationTypeCode(), "Simülasyon çalıştırılıyor...");

        Task<SimulationRun> task = new Task<>() {
            @Override
            protected SimulationRun call() {
                return simulationRunService.executeExperiment(targetExperimentId);
            }
        };

        task.setOnSucceeded(e -> {
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            SimulationRun run = task.getValue();
            statusBar.setLastDuration(elapsedMs);
            refreshExperiments();
            if (selectedExperiment != null && selectedExperiment.getId() == targetExperimentId) {
                detailPane.setRunningState(false);
                detailPane.showFeedback("Simülasyon tamamlandı (" + run.getDisplayName() + ").", false);
                loadRuns(targetExperimentId, run.getId());
            }
        });

        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            String msg = ex != null && ex.getMessage() != null ? ex.getMessage() : "Simülasyon çalıştırılamadı.";
            if (selectedExperiment != null && selectedExperiment.getId() == targetExperimentId) {
                detailPane.setRunningState(false);
                detailPane.showFeedback(msg, true);
                loadRuns(targetExperimentId, null);
            }
        });

        Thread worker = new Thread(task, "motuslab-sim-runner");
        worker.setDaemon(true);
        worker.start();
    }

    private void handleSaveParameters() {
        if (saveParametersSilently()) {
            detailPane.showFeedback("Parametreler kaydedildi.", false);
        }
    }

    private boolean saveParametersSilently() {
        if (selectedExperiment == null) {
            return false;
        }
        detailPane.clearFeedback();
        try {
            Map<Integer, Double> values = detailPane.readParameterValues();
            experimentService.updateExperimentParameters(selectedExperiment.getId(), values);
            detailPane.markParametersSaved();
            return true;
        } catch (NumberFormatException ex) {
            detailPane.showFeedback("Tüm parametreler geçerli bir sayı olmalıdır.", true);
            return false;
        } catch (MotusLabException ex) {
            detailPane.showFeedback(ex.getMessage(), true);
            return false;
        }
    }

    private void handleEditExperiment(Experiment target) {
        if (target == null) {
            return;
        }
        if (EditExperimentDialog.show(target, experimentService)) {
            int expId = target.getId();
            refreshExperiments();
            if (selectedExperiment != null && selectedExperiment.getId() == expId) {
                cachedExperiments.stream()
                        .filter(e -> e.getId() == expId)
                        .findFirst()
                        .ifPresent(updated -> {
                            rememberParameterDraft();
                            selectedExperiment = updated;
                            if (detailTab != null) {
                                detailTab.setText(updated.getTitle());
                            }
                            renderSelectedExperiment();
                            if (workspaceLoaded) {
                                detailPane.showFeedback("Deney bilgileri güncellendi.", false);
                            }
                        });
            }
        }
    }

    private void handleShareExperiment(Experiment target) {
        if (target != null) {
            ShareExperimentDialog.show(target, memberService);
        }
    }

    private void handleToggleArchive(Experiment target, boolean archive) {
        if (target == null) {
            return;
        }
        try {
            int expId = target.getId();
            experimentService.setExperimentArchived(expId, archive);
            refreshExperiments();
            if (selectedExperiment != null && selectedExperiment.getId() == expId) {
                cachedExperiments.stream()
                        .filter(e -> e.getId() == expId)
                        .findFirst()
                        .ifPresent(updated -> {
                            rememberParameterDraft();
                            selectedExperiment = updated;
                            renderSelectedExperiment();
                            if (workspaceLoaded) {
                                detailPane.showFeedback(archive ? "Deney arşivlendi." : "Deney arşivden çıkarıldı.", false);
                            }
                        });
            }
        } catch (MotusLabException ex) {
            UiHelper.showError("İşlem başarısız", ex.getMessage());
        }
    }

    private void handleDeleteExperiment(Experiment target) {
        if (target == null) {
            return;
        }
        boolean confirmed = UiHelper.showConfirm(
                "Deneyi Sil",
                target.getTitle(),
                "Bu deney ve tüm çalıştırma geçmişi kalıcı olarak silinecek. Emin misiniz?"
        );
        if (confirmed) {
            try {
                int expId = target.getId();
                experimentService.deleteExperiment(expId);
                if (selectedExperiment != null && selectedExperiment.getId() == expId) {
                    workspaceTabs.getTabs().remove(detailTab);
                    closeExperimentWorkspace();
                }
                parameterDrafts.remove(expId);
                refreshExperiments();
            } catch (MotusLabException ex) {
                UiHelper.showError("Deney silinemedi", ex.getMessage());
            }
        }
    }

    private void showFeedback(String message, boolean isError) {
        detailPane.showFeedback(message, isError);
    }

    private void handleShortcut(KeyEvent e) {
        if (e.getCode() == KeyCode.F5 || (e.isControlDown() && e.getCode() == KeyCode.R)) {
            if (selectedExperiment != null && !selectedExperiment.isArchived()) {
                String perm = "VIEW";
                try {
                    perm = memberService.getEffectivePermission(selectedExperiment);
                } catch (MotusLabException ignored) {
                }
                if ("OWNER".equals(perm) || "EDIT".equals(perm) || "RUN".equals(perm)) {
                    handleRunSimulation("OWNER".equals(perm) || "EDIT".equals(perm));
                }
            }
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.S) {
            if (selectedExperiment != null && !selectedExperiment.isArchived()) {
                handleSaveParameters();
            }
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.B) {
            toggleExplorer();
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.I) {
            toggleInspector();
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.J) {
            toggleBottomDrawer();
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.W) {
            Tab active = workspaceTabs.getSelectionModel().getSelectedItem();
            if (active != null && active.isClosable()) {
                workspaceTabs.getTabs().remove(active);
                closeExperimentWorkspace();
            }
            e.consume();
        }
    }

    private void openDefaultComparison() {
        if (!cachedExperiments.isEmpty()) {
            openExperimentWorkspace(cachedExperiments.getFirst());
            if (workspaceLoaded) {
                detailPane.showComparisonMode();
            }
        }
    }
}
