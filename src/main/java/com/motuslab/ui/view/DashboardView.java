package com.motuslab.ui.view;

import com.motuslab.exception.MotusLabException;
import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentParameter;
import com.motuslab.model.RunSample;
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
import com.motuslab.ui.component.RunResultPane;
import com.motuslab.ui.component.StatusBar;
import com.motuslab.ui.dialog.EditExperimentDialog;
import com.motuslab.ui.dialog.NewExperimentDialog;
import com.motuslab.ui.dialog.ShareExperimentDialog;
import javafx.concurrent.Task;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import org.kordamp.ikonli.feather.Feather;

import java.util.List;
import java.util.Map;

public class DashboardView extends BorderPane {

    private final ExperimentService experimentService;
    private final SimulationRunService simulationRunService;
    private final ExperimentMemberService memberService;

    private final ActivityBar activityBar;
    private final ExplorerPane explorerPane;
    private final BottomDrawer bottomDrawer;
    private final StatusBar statusBar;

    private final SplitPane mainSplitPane = new SplitPane();
    private final SplitPane centerSplitPane = new SplitPane();
    private final TabPane workspaceTabs = new TabPane();

    private final OverviewView overviewView;
    private final ExperimentLibraryView experimentsView;
    private final ExperimentLibraryView archiveView;
    private final ComparisonView comparisonView;
    private final ProfileAdminView profileAdminView;
    private final ExperimentDetailPane detailPane;
    private final RunResultPane runResultPane;
    private final PlaybackPane playbackPane = new PlaybackPane();

    private Tab overviewTab;
    private Tab experimentsTab;
    private Tab comparisonTab;
    private Tab archiveTab;
    private Tab managementTab;
    private Tab detailTab;
    private Tab playbackTab;

    private boolean explorerVisible = true;
    private double lastExplorerDivider = 0.19;

    private boolean drawerVisible = false;
    private double lastDrawerDivider = 0.72;

    private List<Experiment> cachedExperiments = List.of();
    private Experiment selectedExperiment;

    public DashboardView(
            User currentUser,
            ExperimentService experimentService,
            SimulationRunService simulationRunService,
            ExperimentMemberService memberService,
            Runnable onLogout
    ) {
        this.experimentService = experimentService;
        this.simulationRunService = simulationRunService;
        this.memberService = memberService;

        this.activityBar = new ActivityBar(currentUser, this::handleActivitySelect, onLogout);
        this.bottomDrawer = new BottomDrawer(this::toggleBottomDrawer);
        this.statusBar = new StatusBar(currentUser, this::toggleBottomDrawer);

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
                this::openComparisonTab,
                this::openExperimentWorkspace
        );

        this.experimentsView = new ExperimentLibraryView(
                currentUser,
                false,
                this::handleNewExperiment,
                this::openExperimentWorkspace
        );

        this.archiveView = new ExperimentLibraryView(
                currentUser,
                true,
                null,
                this::openExperimentWorkspace
        );

        this.comparisonView = new ComparisonView(simulationRunService);
        this.profileAdminView = new ProfileAdminView(currentUser, new AdminService());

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
                this::openOverviewTab,
                this::handleRunSimulation,
                this::handleSaveParameters,
                () -> handleEditExperiment(selectedExperiment),
                () -> handleShareExperiment(selectedExperiment),
                archive -> handleToggleArchive(selectedExperiment, archive),
                () -> handleDeleteExperiment(selectedExperiment),
                this::openComparisonTab,
                run -> {
                    runResultPane.render(selectedExperiment, run);
                    updateStatusBarAndDrawerForRun(run);
                }
        );
        this.detailPane = new ExperimentDetailPane(runResultPane, actions);

        workspaceTabs.getStyleClass().add("ml-workbench-tabs");
        workspaceTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.SELECTED_TAB);
        workspaceTabs.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) ->
                syncActivityAndStatus(newTab)
        );

        centerSplitPane.setOrientation(Orientation.VERTICAL);
        centerSplitPane.getStyleClass().add("ml-workbench-split");
        centerSplitPane.getItems().add(workspaceTabs);
        SplitPane.setResizableWithParent(bottomDrawer, false);

        SplitPane.setResizableWithParent(explorerPane, false);
        mainSplitPane.getStyleClass().add("ml-workbench-split");
        mainSplitPane.getItems().addAll(explorerPane, centerSplitPane);
        mainSplitPane.setDividerPositions(lastExplorerDivider);

        setLeft(activityBar);
        setCenter(mainSplitPane);
        setBottom(statusBar);

        activityBar.setExplorerOpen(true);
        statusBar.setDrawerOpen(false);
        bottomDrawer.log("MotusLab çalışma alanı hazır.", false);

        refreshExperiments();
        openOverviewTab();

        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                newScene.addEventFilter(KeyEvent.KEY_PRESSED, this::handleShortcut);
            }
        });
    }

    private void handleActivitySelect(ActivityBar.Item item) {
        switch (item) {
            case EXPLORER -> toggleExplorer();
            case OVERVIEW -> openOverviewTab();
            case EXPERIMENTS -> openExperimentsTab();
            case PLAYBACK -> openPlaybackTab();
            case COMPARISON -> openComparisonTab();
            case ARCHIVE -> openArchiveTab();
            case MANAGEMENT -> openManagementTab();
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
        statusBar.setDrawerOpen(drawerVisible);
    }

    private Tab openOrSelectTab(Tab existing, String title, Feather icon, Node content, boolean closable, Runnable onClosed) {
        if (existing != null && workspaceTabs.getTabs().contains(existing)) {
            workspaceTabs.getSelectionModel().select(existing);
            return existing;
        }
        Tab tab = new Tab(title, content);
        tab.setGraphic(UiHelper.icon(icon, 13));
        tab.setClosable(closable);
        if (onClosed != null) {
            tab.setOnClosed(e -> onClosed.run());
        }
        workspaceTabs.getTabs().add(tab);
        workspaceTabs.getSelectionModel().select(tab);
        return tab;
    }

    private void openOverviewTab() {
        refreshExperiments();
        overviewTab = openOrSelectTab(overviewTab, "Genel Bakış", Feather.HOME, overviewView, false, null);
    }

    private void openExperimentsTab() {
        refreshExperiments();
        experimentsTab = openOrSelectTab(experimentsTab, "Deneyler", Feather.LAYERS, experimentsView, true, () -> experimentsTab = null);
    }

    private void openPlaybackTab() {
        playbackTab = openOrSelectTab(playbackTab, "Canlı Sahne", Feather.PLAY_CIRCLE, playbackPane, true, () -> {
            playbackPane.stop();
            playbackTab = null;
        });
    }

    private void openComparisonTab() {
        refreshExperiments();
        comparisonView.setExperiments(cachedExperiments, selectedExperiment);
        comparisonTab = openOrSelectTab(comparisonTab, "Karşılaştırma", Feather.GIT_MERGE, comparisonView, true, () -> comparisonTab = null);
    }

    private void openArchiveTab() {
        refreshExperiments();
        archiveTab = openOrSelectTab(archiveTab, "Arşiv", Feather.ARCHIVE, archiveView, true, () -> archiveTab = null);
    }

    private void openManagementTab() {
        profileAdminView.refresh();
        managementTab = openOrSelectTab(managementTab, "Profil / Yönetim", Feather.USER, profileAdminView, true, () -> managementTab = null);
    }

    private void openExperimentWorkspace(Experiment experiment) {
        if (experiment == null) {
            return;
        }
        this.selectedExperiment = experiment;
        renderSelectedExperiment();

        if (detailTab != null && workspaceTabs.getTabs().contains(detailTab)) {
            detailTab.setText(experiment.getTitle());
            workspaceTabs.getSelectionModel().select(detailTab);
        } else {
            detailTab = openOrSelectTab(
                    null,
                    experiment.getTitle(),
                    Feather.SLIDERS,
                    detailPane,
                    true,
                    () -> {
                        detailTab = null;
                        selectedExperiment = null;
                        bottomDrawer.setSamples(List.of());
                        playbackPane.load(null, null, List.of());
                    }
            );
        }
        statusBar.setContext(experiment.getSimulationTypeCode(), experiment.getTitle());
    }

    private void syncActivityAndStatus(Tab tab) {
        if (tab == null) {
            statusBar.clearContext();
            return;
        }
        if (tab == overviewTab) {
            activityBar.setActive(ActivityBar.Item.OVERVIEW);
            statusBar.setContext("Genel Bakış", cachedExperiments.size() + " deney");
        } else if (tab == experimentsTab) {
            activityBar.setActive(ActivityBar.Item.EXPERIMENTS);
            statusBar.setContext("Deney Kütüphanesi", "");
        } else if (tab == playbackTab) {
            activityBar.setActive(ActivityBar.Item.PLAYBACK);
            statusBar.setContext("Canlı Sahne", selectedExperiment != null ? selectedExperiment.getTitle() : "");
        } else if (tab == comparisonTab) {
            activityBar.setActive(ActivityBar.Item.COMPARISON);
            statusBar.setContext("Karşılaştırma", "");
        } else if (tab == archiveTab) {
            activityBar.setActive(ActivityBar.Item.ARCHIVE);
            statusBar.setContext("Arşiv", "");
        } else if (tab == managementTab) {
            activityBar.setActive(ActivityBar.Item.MANAGEMENT);
            statusBar.setContext("Profil / Yönetim", "");
        } else if (tab == detailTab && selectedExperiment != null) {
            activityBar.setActive(ActivityBar.Item.EXPERIMENTS);
            statusBar.setContext(selectedExperiment.getSimulationTypeCode(), selectedExperiment.getTitle());
        }
    }

    private void updateStatusBarAndDrawerForRun(SimulationRun run) {
        if (selectedExperiment == null) {
            return;
        }
        if (run == null) {
            bottomDrawer.setSamples(List.of());
            playbackPane.load(selectedExperiment, null, List.of());
            statusBar.setContext(selectedExperiment.getSimulationTypeCode(), selectedExperiment.getTitle());
            return;
        }
        if ("COMPLETED".equals(run.getStatus())) {
            try {
                List<RunSample> samples = simulationRunService.getSamplesByRun(run.getId());
                bottomDrawer.setSamples(samples);
                playbackPane.load(selectedExperiment, run, samples);
                statusBar.setContext(
                        selectedExperiment.getSimulationTypeCode(),
                        selectedExperiment.getTitle() + " · " + run.getDisplayName() + " · " + samples.size() + " örnek"
                );
            } catch (MotusLabException ex) {
                bottomDrawer.setSamples(List.of());
                playbackPane.load(selectedExperiment, null, List.of());
                bottomDrawer.log("Örnekler yüklenemedi: " + ex.getMessage(), true);
            }
        } else {
            bottomDrawer.setSamples(List.of());
            playbackPane.load(selectedExperiment, null, List.of());
            statusBar.setContext(
                    selectedExperiment.getSimulationTypeCode(),
                    selectedExperiment.getTitle() + " · " + run.getDisplayName() + " (" + run.getStatus() + ")"
            );
        }
    }

    private void renderSelectedExperiment() {
        if (selectedExperiment == null) {
            detailPane.renderEmpty();
            return;
        }

        String permission;
        try {
            permission = memberService.getEffectivePermission(selectedExperiment);
        } catch (MotusLabException ex) {
            permission = "VIEW";
        }

        try {
            List<ExperimentParameter> params = experimentService.getExperimentParameters(selectedExperiment.getId());
            detailPane.renderExperiment(selectedExperiment, permission, params);
            loadRuns(selectedExperiment.getId(), null);
        } catch (MotusLabException ex) {
            detailPane.renderExperiment(selectedExperiment, permission, List.of());
            detailPane.showFeedback(ex.getMessage(), true);
        }
    }

    private void refreshExperiments() {
        try {
            cachedExperiments = experimentService.getMyExperiments();
            explorerPane.setExperiments(cachedExperiments);
            overviewView.setExperiments(cachedExperiments);
            experimentsView.setExperiments(cachedExperiments);
            archiveView.setExperiments(cachedExperiments);
        } catch (MotusLabException ex) {
            UiHelper.showError("Deneyler yüklenemedi", ex.getMessage());
        }
    }

    private void handleNewExperiment() {
        NewExperimentDialog.show(experimentService).ifPresent(created -> {
            bottomDrawer.log("Yeni deney oluşturuldu: " + created.getTitle(), false);
            refreshExperiments();
            openExperimentWorkspace(created);
        });
    }

    private void loadRuns(int experimentId, Integer selectRunId) {
        try {
            List<SimulationRun> runs = simulationRunService.getRunsByExperiment(experimentId);
            detailPane.setRuns(runs, selectRunId);
            if (runs.isEmpty()) {
                runResultPane.render(selectedExperiment, null);
                updateStatusBarAndDrawerForRun(null);
            }
        } catch (MotusLabException ex) {
            detailPane.showFeedback(ex.getMessage(), true);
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
        String expTitle = selectedExperiment.getTitle();
        long startNs = System.nanoTime();

        detailPane.setRunningState(true);
        detailPane.clearFeedback();
        statusBar.setContext(selectedExperiment.getSimulationTypeCode(), "Simülasyon çalıştırılıyor...");
        bottomDrawer.log("Simülasyon başlatıldı: " + expTitle, false);

        Task<SimulationRun> task = new Task<>() {
            @Override
            protected SimulationRun call() {
                return simulationRunService.executeExperiment(targetExperimentId);
            }
        };

        task.setOnSucceeded(e -> {
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            SimulationRun run = task.getValue();
            bottomDrawer.log("Tamamlandı: " + expTitle + " (" + run.getDisplayName() + ") — " + elapsedMs + " ms", false);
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
            bottomDrawer.log("Hata (" + expTitle + "): " + msg, true);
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
            bottomDrawer.log("Parametreler kaydedildi: " + selectedExperiment.getTitle(), false);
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
                            selectedExperiment = updated;
                            if (detailTab != null) {
                                detailTab.setText(updated.getTitle());
                            }
                            renderSelectedExperiment();
                            detailPane.showFeedback("Deney bilgileri güncellendi.", false);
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
            bottomDrawer.log((archive ? "Arşivlendi: " : "Arşivden çıkarıldı: ") + target.getTitle(), false);
            refreshExperiments();
            if (selectedExperiment != null && selectedExperiment.getId() == expId) {
                cachedExperiments.stream()
                        .filter(e -> e.getId() == expId)
                        .findFirst()
                        .ifPresent(updated -> {
                            selectedExperiment = updated;
                            renderSelectedExperiment();
                            detailPane.showFeedback(archive ? "Deney arşivlendi." : "Deney arşivden çıkarıldı.", false);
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
                bottomDrawer.log("Deney silindi: " + target.getTitle(), false);
                if (selectedExperiment != null && selectedExperiment.getId() == expId) {
                    selectedExperiment = null;
                    bottomDrawer.setSamples(List.of());
                    playbackPane.load(null, null, List.of());
                    if (detailTab != null) {
                        workspaceTabs.getTabs().remove(detailTab);
                        detailTab = null;
                    }
                    openOverviewTab();
                }
                refreshExperiments();
            } catch (MotusLabException ex) {
                UiHelper.showError("Deney silinemedi", ex.getMessage());
            }
        }
    }

    private void showFeedback(String message, boolean isError) {
        detailPane.showFeedback(message, isError);
        bottomDrawer.log(message, isError);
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
        } else if (e.isControlDown() && e.getCode() == KeyCode.J) {
            toggleBottomDrawer();
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.W) {
            Tab active = workspaceTabs.getSelectionModel().getSelectedItem();
            if (active != null && active.isClosable()) {
                workspaceTabs.getTabs().remove(active);
                if (active.getOnClosed() != null) {
                    active.getOnClosed().handle(null);
                }
            }
            e.consume();
        }
    }
}