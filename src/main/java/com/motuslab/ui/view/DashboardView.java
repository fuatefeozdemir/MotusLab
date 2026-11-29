package com.motuslab.ui.view;

import com.motuslab.exception.MotusLabException;
import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentParameter;
import com.motuslab.model.RunMetric;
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
import com.motuslab.ui.UiTasks;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;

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
    private boolean workspaceLoading;
    private boolean runsRefreshPending;
    private boolean compareOnOpen;
    private String selectedPermission = "NONE";
    private RunSelection selectedRun;
    private long workspaceVersion;
    private long runSelectionVersion;
    private Task<?> experimentsLoad;
    private Task<?> workspaceLoad;
    private Task<?> runsLoad;
    private final Set<Integer> parameterWrites = new HashSet<>();
    private final Set<Integer> simulations = new HashSet<>();

    private record ExperimentDetails(String permission, List<ExperimentParameter> parameters) {}

    private record ChartData(List<RunMetric> metrics, boolean canManage) {}

    private record AuditData(List<RunParameterSnapshot> snapshots, List<RunStatusHistory> history) {}

    private static final class RunPart<T> {
        private Task<?> task;
        private T data;
        private String error;

        private void cancel() {
            if (task != null) {
                task.cancel(false);
            }
        }
    }

    private static final class RunSelection {
        private final Experiment experiment;
        private final SimulationRun run;
        private final RunPart<List<RunSample>> samples = new RunPart<>();
        private final RunPart<ChartData> charts = new RunPart<>();
        private final RunPart<AuditData> audit = new RunPart<>();
        private boolean chartsRendered;
        private boolean playbackRendered;
        private boolean drawerRendered;

        private RunSelection(Experiment experiment, SimulationRun run) {
            this.experiment = experiment;
            this.run = run;
            if (!"COMPLETED".equals(run.getStatus())) {
                samples.data = List.of();
            }
        }

        private void cancelLoads() {
            samples.cancel();
            charts.cancel();
            audit.cancel();
        }
    }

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
                experiment -> openExperimentWorkspace(experiment, true),
                this::openExperimentWorkspace
        );
        this.overviewView.getStyleClass().add("ml-island");

        this.comparisonView = new ComparisonView(simulationRunService);

        this.runResultPane = new RunResultPane(
                simulationRunService,
                new CsvExportService(),
                this::showFeedback,
                experimentId -> {
                    refreshExperiments();
                    if (isSelectedExperiment(experimentId)) {
                        refreshRuns(null);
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
                this::openComparison,
                this::handleRunSelected,
                this::updateVisibleRunPanels,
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

        statusBar.setContext("Hazır", "Deneyler yükleniyor...");
        refreshExperiments();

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
            updateVisibleRunPanels();
        }
        activityBar.setDrawerOpen(drawerVisible);
    }

    private void openExperimentWorkspace(Experiment experiment) {
        openExperimentWorkspace(experiment, false);
    }

    private void openExperimentWorkspace(Experiment experiment, boolean openComparison) {
        if (experiment == null) {
            return;
        }
        boolean alreadySelected = selectedExperiment != null
                && selectedExperiment.getId() == experiment.getId()
                && detailTab != null
                && workspaceTabs.getTabs().contains(detailTab);

        if (alreadySelected && (workspaceLoading || workspaceLoaded)) {
            workspaceTabs.getSelectionModel().select(detailTab);
            if (openComparison) {
                if (workspaceLoaded) {
                    detailPane.showComparisonMode();
                } else {
                    compareOnOpen = true;
                }
            }
            return;
        }

        rememberParameterDraft();
        this.selectedExperiment = experiment;
        compareOnOpen = openComparison;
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
        compareOnOpen = false;
        resetWorkspace();
        statusBar.setContext("Hazır", cachedExperiments.size() + " deney");
    }

    private void resetWorkspace() {
        workspaceVersion++;
        workspaceLoaded = false;
        workspaceLoading = false;
        runsRefreshPending = false;
        selectedPermission = "NONE";
        if (workspaceLoad != null) {
            workspaceLoad.cancel(false);
        }
        if (runsLoad != null) {
            runsLoad.cancel(false);
        }
        comparisonView.clear();
        detailPane.renderEmpty();
        detailPane.setRuns(List.of(), null);
    }

    private void handleRunSelected(SimulationRun run) {
        runSelectionVersion++;
        if (selectedRun != null) {
            selectedRun.cancelLoads();
        }
        runResultPane.clear();
        selectedRun = selectedExperiment == null || run == null ? null : new RunSelection(selectedExperiment, run);
        if (selectedRun == null && selectedExperiment != null) {
            statusBar.setContext(selectedExperiment.getSimulationTypeCode(), selectedExperiment.getTitle());
        }
        updateVisibleRunPanels();
        updateRunStatus();
    }

    private void updateVisibleRunPanels() {
        boolean chartsVisible = detailPane.isChartsMode();
        boolean playbackVisible = detailPane.isPlaybackMode();
        RunSelection selection = selectedRun;
        if (selection == null) {
            if (chartsVisible) {
                runResultPane.showMessage("Sonuçları incelemek için simülasyonu çalıştırın veya üstteki listeden bir çalıştırma seçin.");
            }
            if (playbackVisible) {
                playbackPane.clear();
            }
            if (drawerVisible) {
                bottomDrawer.clear();
            }
            return;
        }

        if (chartsVisible) {
            updateCharts(selection);
        }
        if (playbackVisible) {
            updatePlayback(selection);
        }
        if (drawerVisible) {
            updateDrawer(selection);
        }
        if (chartsVisible || playbackVisible || drawerVisible) {
            loadRunPart(selection, selection.samples, () -> simulationRunService.getSamplesByRun(selection.run.getId()));
        }
    }

    private void updateCharts(RunSelection selection) {
        if (selection.chartsRendered) {
            return;
        }
        String error = selection.samples.error != null ? selection.samples.error : selection.charts.error;
        ChartData charts = selection.charts.data;
        if (error != null) {
            runResultPane.showMessage("Çalıştırma verileri yüklenemedi: " + error);
            selection.chartsRendered = true;
        } else if (charts != null && selection.samples.data != null) {
            runResultPane.render(selection.experiment, selection.run, selection.samples.data, charts.metrics(), charts.canManage());
            selection.chartsRendered = true;
        } else {
            runResultPane.showMessage("Çalıştırma verileri yükleniyor...");
            loadRunPart(selection, selection.charts, () -> {
                List<RunMetric> metrics = "FAILED".equals(selection.run.getStatus())
                        ? List.of() : simulationRunService.getMetricsByRun(selection.run.getId());
                return new ChartData(metrics, simulationRunService.canManageRun(selection.experiment, selection.run));
            });
        }
    }

    private void updatePlayback(RunSelection selection) {
        if (selection.playbackRendered) {
            return;
        }
        if (selection.samples.error != null) {
            playbackPane.showMessage("Çalıştırma verileri yüklenemedi: " + selection.samples.error);
            selection.playbackRendered = true;
        } else if (selection.samples.data != null) {
            playbackPane.load(selection.experiment, selection.run, selection.samples.data);
            selection.playbackRendered = true;
        } else {
            playbackPane.showMessage("Çalıştırma verileri yükleniyor...");
        }
    }

    private void updateDrawer(RunSelection selection) {
        if (selection.drawerRendered) {
            return;
        }
        String error = selection.samples.error != null ? selection.samples.error : selection.audit.error;
        AuditData audit = selection.audit.data;
        if (error != null) {
            bottomDrawer.showRunState(selection.experiment, selection.run, "Veri yüklenemedi: " + error);
            selection.drawerRendered = true;
        } else if (audit != null && selection.samples.data != null) {
            bottomDrawer.setRunData(selection.experiment, selection.run, selection.samples.data, audit.snapshots(), audit.history());
            selection.drawerRendered = true;
        } else {
            bottomDrawer.showRunState(selection.experiment, selection.run, "Yükleniyor...");
            loadRunPart(selection, selection.audit, () -> new AuditData(
                    simulationRunService.getSnapshotsByRun(selection.run.getId()),
                    simulationRunService.getStatusHistoryByRun(selection.run.getId())));
        }
    }

    private <T> void loadRunPart(RunSelection selection, RunPart<T> part, Callable<T> work) {
        if (part.task != null || part.data != null) {
            return;
        }
        part.task = UiTasks.run(work, data -> {
            if (selectedRun == selection) {
                part.data = data;
                updateVisibleRunPanels();
                updateRunStatus();
            }
        }, error -> {
            if (selectedRun == selection) {
                part.error = UiTasks.errorMessage(error);
                updateVisibleRunPanels();
                updateRunStatus();
            }
        });
    }

    private void updateRunStatus() {
        if (selectedRun == null || simulations.contains(selectedRun.experiment.getId())) {
            return;
        }
        String summary = selectedRun.run.getStatus();
        if (selectedRun.samples.error != null) {
            summary = "Örnekler yüklenemedi";
        } else if ("COMPLETED".equals(summary) && selectedRun.samples.data != null) {
            summary = selectedRun.samples.data.size() + " örnek";
        }
        statusBar.setContext(selectedRun.experiment.getSimulationTypeCode(),
                selectedRun.experiment.getTitle() + " · " + selectedRun.run.getDisplayName() + " · " + summary);
    }

    private void renderSelectedExperiment() {
        resetWorkspace();
        Experiment experiment = selectedExperiment;
        long version = workspaceVersion;
        workspaceLoading = true;
        detailPane.showWorkspaceMessage("Deney yükleniyor...");
        if (parameterWrites.contains(experiment.getId())) {
            return;
        }

        workspaceLoad = UiTasks.run(() -> loadExperimentDetails(experiment), data -> {
            if (version != workspaceVersion) {
                return;
            }
            selectedPermission = data.permission();
            detailPane.renderExperiment(experiment, selectedPermission, data.parameters());
            if (!data.parameters().isEmpty() && canEditSelectedExperiment()) {
                Map<Integer, String> draft = parameterDrafts.remove(experiment.getId());
                if (draft != null) {
                    detailPane.restoreParameterDraft(draft);
                }
            }
            detailPane.setRunningState(simulations.contains(experiment.getId()));
            loadRuns(null, true);
        }, error -> {
            if (version == workspaceVersion) {
                workspaceLoading = false;
                detailPane.showWorkspaceMessage("Deney yüklenemedi: " + UiTasks.errorMessage(error));
                statusBar.setContext(experiment.getSimulationTypeCode(), experiment.getTitle());
            }
        });
    }

    private ExperimentDetails loadExperimentDetails(Experiment experiment) {
        String permission;
        try {
            permission = memberService.getEffectivePermission(experiment);
        } catch (MotusLabException ex) {
            permission = "VIEW";
        }
        return new ExperimentDetails(permission, experimentService.getExperimentParameters(experiment.getId()));
    }

    private void refreshExperiments() {
        if (experimentsLoad != null) {
            experimentsLoad.cancel(false);
        }
        long version = workspaceVersion;
        experimentsLoad = UiTasks.run(experimentService::getMyExperiments, experiments -> {
            cachedExperiments = experiments;
            explorerPane.setExperiments(experiments);
            overviewView.setExperiments(experiments);
            if (selectedExperiment == null) {
                statusBar.setContext("Hazır", experiments.size() + " deney");
            } else if (version == workspaceVersion) {
                Experiment current = selectedExperiment;
                experiments.stream().filter(e -> e.getId() == current.getId()).findFirst()
                        .filter(e -> e.isArchived() != current.isArchived()
                                || !Objects.equals(e.getTitle(), current.getTitle())
                                || !Objects.equals(e.getDescription(), current.getDescription()))
                        .ifPresent(updated -> {
                            rememberParameterDraft();
                            selectedExperiment = updated;
                            detailTab.setText(updated.getTitle());
                            renderSelectedExperiment();
                        });
            }
        }, error -> {
            if (selectedExperiment == null) {
                statusBar.setContext("Hazır", "Deneyler yüklenemedi");
            }
            UiHelper.showError("Deneyler yüklenemedi", UiTasks.errorMessage(error));
        });
    }

    private void handleNewExperiment() {
        NewExperimentDialog.show(experimentService).ifPresent(created -> {
            refreshExperiments();
            openExperimentWorkspace(created);
        });
    }

    private void loadRuns(Integer selectRunId, boolean initialLoad) {
        if (runsLoad != null) {
            runsLoad.cancel(false);
        }
        int experimentId = selectedExperiment.getId();
        long version = workspaceVersion;
        long selection = runSelectionVersion;
        runsRefreshPending = false;
        runsLoad = UiTasks.run(() -> simulationRunService.getRunsByExperiment(experimentId), runs -> {
            if (version != workspaceVersion) {
                return;
            }
            if (runsRefreshPending) {
                loadRuns(selection == runSelectionVersion ? selectRunId : null, initialLoad);
                return;
            }
            workspaceLoading = false;
            workspaceLoaded = true;
            Integer target = selection == runSelectionVersion ? selectRunId : null;
            if (target == null && selectedRun != null) {
                target = selectedRun.run.getId();
            }
            if (compareOnOpen) {
                compareOnOpen = false;
                detailPane.showComparisonMode();
            }
            detailPane.setRuns(runs, target);
        }, error -> {
            if (version == workspaceVersion) {
                if (runsRefreshPending) {
                    loadRuns(selection == runSelectionVersion ? selectRunId : null, initialLoad);
                    return;
                }
                workspaceLoading = false;
                if (initialLoad) {
                    detailPane.setRuns(List.of(), null);
                    workspaceLoaded = false;
                }
                if (selection == runSelectionVersion || initialLoad) {
                    detailPane.showFeedback(UiTasks.errorMessage(error), true);
                }
            }
        });
    }

    private void refreshRuns(Integer selectRunId) {
        if (workspaceLoading) {
            runsRefreshPending = true;
        } else {
            loadRuns(selectRunId, false);
        }
    }

    private boolean canEditSelectedExperiment() {
        return selectedExperiment != null && !selectedExperiment.isArchived()
                && ("OWNER".equals(selectedPermission) || "EDIT".equals(selectedPermission));
    }

    private void handleRunSimulation() {
        Experiment experiment = selectedExperiment;
        if (experiment == null || workspaceLoading || experiment.isArchived()) {
            return;
        }

        boolean canEdit = canEditSelectedExperiment();
        int experimentId = experiment.getId();
        if ((!canEdit && !"RUN".equals(selectedPermission)) || parameterWrites.contains(experimentId)
                || !simulations.add(experimentId)) {
            return;
        }
        long version = workspaceVersion;
        long selection = runSelectionVersion;
        Runnable start = () -> executeSimulation(experimentId, version, selection);
        if (canEdit) {
            if (!saveParameters(false, start, () -> finishSimulation(experimentId))) {
                finishSimulation(experimentId);
                return;
            }
        } else {
            start.run();
        }
        detailPane.setRunningState(true);
    }

    private void executeSimulation(int experimentId, long version, long selection) {
        long startNs = System.nanoTime();
        if (version == workspaceVersion && selection == runSelectionVersion) {
            detailPane.clearFeedback();
            statusBar.setContext(selectedExperiment.getSimulationTypeCode(), "Simülasyon çalıştırılıyor...");
        }
        UiTasks.run(() -> simulationRunService.executeExperiment(experimentId), run -> {
            finishSimulation(experimentId);
            refreshExperiments();
            if (isSelectedExperiment(experimentId)) {
                boolean sameSelection = version == workspaceVersion && selection == runSelectionVersion;
                if (sameSelection) {
                    statusBar.setLastDuration((System.nanoTime() - startNs) / 1_000_000L);
                    detailPane.showFeedback("Simülasyon tamamlandı (" + run.getDisplayName() + ").", false);
                }
                refreshRuns(sameSelection ? run.getId() : null);
            }
        }, error -> {
            finishSimulation(experimentId);
            if (isSelectedExperiment(experimentId)) {
                if (version == workspaceVersion && selection == runSelectionVersion) {
                    detailPane.showFeedback(UiTasks.errorMessage(error), true);
                }
                refreshRuns(null);
            }
        });
    }

    private void finishSimulation(int experimentId) {
        simulations.remove(experimentId);
        if (isSelectedExperiment(experimentId)) {
            detailPane.setRunningState(false);
        }
    }

    private void handleSaveParameters() {
        saveParameters(true, () -> {}, () -> {});
    }

    private boolean saveParameters(boolean showSuccess, Runnable onSaved, Runnable onFailed) {
        if (!canEditSelectedExperiment() || workspaceLoading) {
            return false;
        }
        int experimentId = selectedExperiment.getId();
        if (parameterWrites.contains(experimentId)) {
            return false;
        }

        long version = workspaceVersion;
        long selection = runSelectionVersion;
        Map<Integer, String> submittedTexts = detailPane.getParameterTexts();
        Map<Integer, Double> values;
        detailPane.clearFeedback();
        try {
            values = detailPane.readParameterValues();
        } catch (NumberFormatException ex) {
            detailPane.showFeedback("Tüm parametreler geçerli bir sayı olmalıdır.", true);
            return false;
        }

        parameterWrites.add(experimentId);
        detailPane.setSavingParameters(true);
        UiTasks.run(() -> {
            experimentService.updateExperimentParameters(experimentId, values);
            return null;
        }, ignored -> {
            parameterWrites.remove(experimentId);
            Map<Integer, String> draft = parameterDrafts.get(experimentId);
            if (draft != null) {
                draft.entrySet().removeIf(entry -> Objects.equals(submittedTexts.get(entry.getKey()), entry.getValue()));
                if (draft.isEmpty()) {
                    parameterDrafts.remove(experimentId);
                }
            }
            if (version == workspaceVersion) {
                detailPane.markParametersSaved(submittedTexts);
                detailPane.setSavingParameters(false);
                if (showSuccess && selection == runSelectionVersion) {
                    detailPane.showFeedback("Parametreler kaydedildi.", false);
                }
            } else if (isSelectedExperiment(experimentId)) {
                renderSelectedExperiment();
            }
            onSaved.run();
        }, error -> {
            parameterWrites.remove(experimentId);
            onFailed.run();
            if (version == workspaceVersion) {
                detailPane.setSavingParameters(false);
                if (selection == runSelectionVersion) {
                    detailPane.showFeedback(UiTasks.errorMessage(error), true);
                }
            } else if (isSelectedExperiment(experimentId)) {
                renderSelectedExperiment();
            }
        });
        return true;
    }

    private boolean isSelectedExperiment(int experimentId) {
        return selectedExperiment != null && selectedExperiment.getId() == experimentId;
    }

    private void handleEditExperiment(Experiment target) {
        if (target != null && EditExperimentDialog.show(target, experimentService)) {
            refreshExperiments();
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
        long version = workspaceVersion;
        UiTasks.run(() -> {
            experimentService.setExperimentArchived(target.getId(), archive);
            return null;
        }, ignored -> refreshExperiments(), error -> {
            if (version == workspaceVersion) {
                UiHelper.showError("İşlem başarısız", UiTasks.errorMessage(error));
            }
        });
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
            int experimentId = target.getId();
            long version = workspaceVersion;
            UiTasks.run(() -> {
                experimentService.deleteExperiment(experimentId);
                return null;
            }, ignored -> {
                if (isSelectedExperiment(experimentId)) {
                    workspaceTabs.getTabs().remove(detailTab);
                    closeExperimentWorkspace();
                }
                parameterDrafts.remove(experimentId);
                refreshExperiments();
            }, error -> {
                if (version == workspaceVersion) {
                    UiHelper.showError("Deney silinemedi", UiTasks.errorMessage(error));
                }
            });
        }
    }

    private void showFeedback(String message, boolean isError) {
        detailPane.showFeedback(message, isError);
    }

    private void handleShortcut(KeyEvent e) {
        if (e.getCode() == KeyCode.F5 || (e.isControlDown() && e.getCode() == KeyCode.R)) {
            handleRunSimulation();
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

    private void openComparison() {
        if (cachedExperiments.stream().anyMatch(experiment -> experiment.getId() == selectedExperiment.getId())) {
            comparisonView.setExperiments(cachedExperiments, selectedExperiment);
        } else {
            List<Experiment> choices = new ArrayList<>(cachedExperiments);
            choices.addFirst(selectedExperiment);
            comparisonView.setExperiments(choices, selectedExperiment);
        }
    }
}
