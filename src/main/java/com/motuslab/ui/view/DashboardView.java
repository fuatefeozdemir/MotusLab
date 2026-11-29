package com.motuslab.ui.view;

import com.motuslab.exception.AuthorizationException;
import com.motuslab.exception.MotusLabException;
import com.motuslab.exception.NotFoundException;
import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentParameter;
import com.motuslab.model.RunMetric;
import com.motuslab.model.RunParameterSnapshot;
import com.motuslab.model.RunSample;
import com.motuslab.model.RunStatusHistory;
import com.motuslab.model.SimulationRun;
import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.service.AppPreferences;
import com.motuslab.service.AppPreferences.RecentWorkspace;
import com.motuslab.service.ExperimentMemberService;
import com.motuslab.service.ExperimentService;
import com.motuslab.service.SimulationRunService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import com.motuslab.ui.component.ActivityBar;
import com.motuslab.ui.component.BottomDrawer;
import com.motuslab.ui.component.CommandPalette;
import com.motuslab.ui.component.ExperimentDetailPane;
import com.motuslab.ui.component.ExperimentDetailPane.Mode;
import com.motuslab.ui.component.ExplorerPane;
import com.motuslab.ui.component.PlaybackPane;
import com.motuslab.ui.component.RightToolBar;
import com.motuslab.ui.component.RunActionsPane;
import com.motuslab.ui.component.RunResultPane;
import com.motuslab.ui.component.StatusBar;
import com.motuslab.ui.dialog.EditExperimentDialog;
import com.motuslab.ui.dialog.NewExperimentDialog;
import com.motuslab.ui.dialog.AdminDialog;
import com.motuslab.ui.dialog.ProfileDialog;
import com.motuslab.ui.dialog.SettingsDialog;
import com.motuslab.ui.dialog.ShareExperimentDialog;
import javafx.collections.ListChangeListener;
import javafx.concurrent.Task;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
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
import java.util.function.Supplier;

import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.observe;
import static com.motuslab.ui.I18n.runName;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

public class DashboardView extends BorderPane {

    private static final double DEFAULT_EXPLORER_DIVIDER = 0.20;
    private static final double DEFAULT_DRAWER_DIVIDER = 0.72;

    private final User currentUser;
    private final ExperimentService experimentService;
    private final SimulationRunService simulationRunService;
    private final ExperimentMemberService memberService;
    private final AdminService adminService = new AdminService();
    private final AppPreferences preferences;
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
    private final CommandPalette commandPalette = new CommandPalette();

    private final OverviewView overviewView;
    private final Map<Integer, ExperimentWorkspace> openWorkspaces = new HashMap<>();
    private ExperimentWorkspace activeWorkspace;
    private RunSelection displayedDrawerRun;

    private boolean explorerVisible = true;
    private double lastExplorerDivider = DEFAULT_EXPLORER_DIVIDER;
    private boolean inspectorVisible = true;
    private boolean drawerVisible = false;
    private double lastDrawerDivider = DEFAULT_DRAWER_DIVIDER;
    private PanelLayout focusLayout;

    private List<Experiment> cachedExperiments = List.of();
    private RecentWorkspace recentWorkspace;
    private boolean resumeOnFirstCatalog;
    private final Map<Integer, Map<Integer, String>> parameterDrafts = new HashMap<>();
    private Task<?> experimentsLoad;
    private final Set<Integer> parameterWrites = new HashSet<>();
    private final Set<Integer> simulations = new HashSet<>();

    private record ExperimentDetails(String permission, List<ExperimentParameter> parameters) {}

    private record PanelLayout(boolean explorer, boolean inspector, boolean drawer,
                               double explorerDivider, double drawerDivider) {}

    private record AuditData(List<RunParameterSnapshot> snapshots, List<RunStatusHistory> history) {}

    private static final class RunPart<T> {
        private Task<?> task;
        private T data;
        private String error;

        private boolean isLoading() {
            return task != null && data == null && error == null;
        }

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
        private final RunPart<List<RunMetric>> metrics = new RunPart<>();
        private final RunPart<Boolean> management = new RunPart<>();
        private final RunPart<AuditData> audit = new RunPart<>();
        private boolean chartsRendered;
        private boolean playbackRendered;

        private RunSelection(Experiment experiment, SimulationRun run) {
            this.experiment = experiment;
            this.run = run;
            if (!"COMPLETED".equals(run.getStatus())) {
                samples.data = List.of();
            }
            if ("FAILED".equals(run.getStatus())) {
                metrics.data = List.of();
            }
        }

        private void cancelLoads() {
            samples.cancel();
            metrics.cancel();
            management.cancel();
            audit.cancel();
        }
    }

    public DashboardView(
            User currentUser,
            ExperimentService experimentService,
            SimulationRunService simulationRunService,
            ExperimentMemberService memberService,
            AppPreferences preferences,
            Runnable onLogout
    ) {
        this.currentUser = currentUser;
        this.experimentService = experimentService;
        this.simulationRunService = simulationRunService;
        this.memberService = memberService;
        this.preferences = preferences;
        recentWorkspace = preferences.recentWorkspace(currentUser.getId()).orElse(null);
        resumeOnFirstCatalog = preferences.resumeOnStartup();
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
                this::handleNewExperiment,
                experiment -> openExperimentWorkspace(experiment, true),
                this::openExperimentWorkspace
        );
        this.overviewView.getStyleClass().add("ml-island");

        workspaceTabs.getStyleClass().add("ml-workbench-tabs");
        workspaceTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.ALL_TABS);
        workspaceTabs.getTabs().addListener((ListChangeListener<Tab>) this::onWorkspaceTabsChanged);
        workspaceTabs.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, tab) -> activateWorkspace(tab));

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
        getChildren().add(commandPalette);
        observe(this, () -> {
            if (commandPalette.isVisible()) {
                commandPalette.setEntries(commandEntries());
            }
        });

        activityBar.setExplorerOpen(true);
        activityBar.setDrawerOpen(false);
        rightToolBar.setInspectorOpen(true);

        statusBar.setContext(message("workspace.ready"), message("overview.loading"));
        refreshExperiments();

        EventHandler<KeyEvent> shortcuts = this::handleShortcut;
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (oldScene != null) {
                oldScene.removeEventFilter(KeyEvent.KEY_PRESSED, shortcuts);
                commandPalette.close();
            }
            if (newScene != null) {
                newScene.addEventFilter(KeyEvent.KEY_PRESSED, shortcuts);
            }
        });
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        commandPalette.resizeRelocate(0, 0, getWidth(), getHeight());
    }

    public void openCommandPalette(Node previousFocus) {
        if (commandPalette.isVisible()) {
            commandPalette.close();
            return;
        }
        commandPalette.show(commandEntries(), previousFocus);
    }

    private List<CommandPalette.Entry> commandEntries() {
        ExperimentWorkspace workspace = activeWorkspace;
        List<CommandPalette.Entry> entries = new ArrayList<>();
        if (workspace != null) {
            if (workspace.canStartSimulation()) {
                entries.add(new CommandPalette.Entry(tr("ui.runActiveExperiment"), tr("palette.command"), workspace::handleRunSimulation));
            }
            entries.add(new CommandPalette.Entry(tr("mode.charts"), tr("palette.view"), () -> workspace.showMode(Mode.CHARTS)));
            entries.add(new CommandPalette.Entry(tr("mode.playback"), tr("palette.view"), () -> workspace.showMode(Mode.PLAYBACK)));
            entries.add(new CommandPalette.Entry(tr("mode.compare"), tr("palette.view"), () -> workspace.showMode(Mode.COMPARISON)));
            String focusAction = focusLayout == null ? tr("ui.enterFocusMode") : tr("ui.exitFocusMode");
            entries.add(new CommandPalette.Entry(focusAction, tr("palette.command"), this::toggleFocusMode));
        }
        for (Experiment experiment : cachedExperiments) {
            entries.add(new CommandPalette.Entry(experiment.getTitle(), tr("experiment.name"), () -> openExperimentWorkspace(experiment)));
        }
        return entries;
    }

    public void openProfileDialog() {
        ProfileDialog.show(getScene().getWindow(), currentUser, adminService);
    }

    public void openAdminDialog() {
        AdminDialog.show(getScene().getWindow(), currentUser, adminService);
    }

    public void confirmLogout() {
        if (onLogout != null && UiHelper.showConfirm(
                "ui.signOut", message("ui.doYouWantToSignOut"),
                "ui.anyUnsavedParameterChangesWillBeLost")) {
            onLogout.run();
        }
    }

    public void openSettingsDialog() {
        SettingsDialog.show(getScene().getWindow(), preferences, this::resetPanelLayout,
                () -> openWorkspaces.values().forEach(ExperimentWorkspace::applyPlaybackDefaults));
    }

    private void resetPanelLayout() {
        exitFocusMode();
        setDrawerVisible(false);
        lastDrawerDivider = DEFAULT_DRAWER_DIVIDER;
        setExplorerVisible(true);
        lastExplorerDivider = DEFAULT_EXPLORER_DIVIDER;
        mainSplitPane.setDividerPositions(lastExplorerDivider);
        setInspectorVisible(true);
        applyCss();
        layout();
        openWorkspaces.values().forEach(workspace -> workspace.detailPane.resetInspectorDivider());
    }

    private void syncEmptyState() {
        boolean hasTabs = !workspaceTabs.getTabs().isEmpty();
        workspaceTabs.setVisible(hasTabs);
        workspaceTabs.setManaged(hasTabs);
        overviewView.setVisible(!hasTabs);
        overviewView.setManaged(!hasTabs);
        if (!hasTabs) {
            statusBar.setContext(message("workspace.ready"), message("workspace.experimentCount", cachedExperiments.size()));
        }
    }

    private void handleActivitySelect(ActivityBar.Item item) {
        switch (item) {
            case EXPLORER -> toggleExplorer();
            case DRAWER -> toggleBottomDrawer();
        }
    }

    private void toggleExplorer() {
        if (focusLayout == null) {
            setExplorerVisible(!explorerVisible);
        }
    }

    private void setExplorerVisible(boolean visible) {
        if (explorerVisible == visible) {
            return;
        }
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
        if (focusLayout == null) {
            setInspectorVisible(!inspectorVisible);
        }
    }

    private void setInspectorVisible(boolean visible) {
        inspectorVisible = visible;
        if (activeWorkspace != null) {
            activeWorkspace.detailPane.setInspectorVisible(inspectorVisible);
        }
        rightToolBar.setInspectorOpen(inspectorVisible);
    }

    private void toggleBottomDrawer() {
        if (focusLayout == null) {
            setDrawerVisible(!drawerVisible);
        }
    }

    private void setDrawerVisible(boolean visible) {
        if (drawerVisible == visible) {
            return;
        }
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
            if (activeWorkspace != null) {
                activeWorkspace.updateVisibleRunPanels();
            } else {
                bottomDrawer.clear();
            }
        }
        activityBar.setDrawerOpen(drawerVisible);
    }

    private void toggleFocusMode() {
        if (focusLayout != null) {
            exitFocusMode();
        } else if (activeWorkspace != null) {
            double[] explorerDividers = mainSplitPane.getDividerPositions();
            double[] drawerDividers = centerSplitPane.getDividerPositions();
            focusLayout = new PanelLayout(explorerVisible, inspectorVisible, drawerVisible,
                    explorerDividers.length > 0 ? explorerDividers[0] : lastExplorerDivider,
                    drawerDividers.length > 0 ? drawerDividers[0] : lastDrawerDivider);
            for (ExperimentWorkspace workspace : openWorkspaces.values()) {
                workspace.detailPane.setInspectorVisible(false);
            }
            setInspectorVisible(false);
            setExplorerVisible(false);
            setDrawerVisible(false);
            activityBar.setDisable(true);
            rightToolBar.setDisable(true);
            activeWorkspace.detailPane.setFocusMode(true);
        }
    }

    private void exitFocusMode() {
        PanelLayout layout = focusLayout;
        if (layout == null) {
            return;
        }
        focusLayout = null;
        lastExplorerDivider = layout.explorerDivider();
        lastDrawerDivider = layout.drawerDivider();
        setExplorerVisible(layout.explorer());
        setDrawerVisible(layout.drawer());
        // Establish the normal editor width before restoring the inspector divider.
        if (layout.inspector() && activeWorkspace != null) {
            applyCss();
            layout();
        }
        setInspectorVisible(layout.inspector());
        activityBar.setDisable(false);
        rightToolBar.setDisable(false);
        if (activeWorkspace != null) {
            activeWorkspace.detailPane.setFocusMode(false);
        }
    }

    private void openExperimentWorkspace(Experiment experiment) {
        openExperimentWorkspace(experiment, false);
    }

    private void openExperimentWorkspace(Experiment experiment, boolean openComparison) {
        openExperimentWorkspace(experiment, openComparison ? Mode.COMPARISON : null, null);
    }

    private void openExperimentWorkspace(Experiment experiment, Mode mode, RecentWorkspace restore) {
        if (experiment == null) {
            return;
        }
        ExperimentWorkspace workspace = openWorkspaces.get(experiment.getId());
        if (workspace == null) {
            workspace = new ExperimentWorkspace(experiment, mode == null ? Mode.CHARTS : mode, restore);
            openWorkspaces.put(experiment.getId(), workspace);
            workspaceTabs.getTabs().add(workspace.tab);
        } else if (mode != null) {
            workspace.showMode(mode);
        }
        workspaceTabs.getSelectionModel().select(workspace.tab);
        workspace.ensureLoaded();
    }

    private void onWorkspaceTabsChanged(ListChangeListener.Change<? extends Tab> change) {
        while (change.next()) {
            for (Tab tab : change.getRemoved()) {
                ExperimentWorkspace workspace = (ExperimentWorkspace) tab.getUserData();
                if (openWorkspaces.remove(workspace.experiment.getId(), workspace)) {
                    workspace.dispose();
                }
            }
        }
        syncEmptyState();
    }

    private void activateWorkspace(Tab tab) {
        if (activeWorkspace != null) {
            activeWorkspace.playbackPane.stop();
        }
        activeWorkspace = tab == null ? null : (ExperimentWorkspace) tab.getUserData();
        displayedDrawerRun = null;
        if (drawerVisible) {
            bottomDrawer.clear();
        }
        explorerPane.selectActiveExperiment(activeWorkspace == null ? null : activeWorkspace.experiment.getId());
        statusBar.clearLastDuration();

        if (activeWorkspace == null) {
            exitFocusMode();
            statusBar.setContext(message("workspace.ready"), message("workspace.experimentCount", cachedExperiments.size()));
            return;
        }
        activeWorkspace.activate();
    }

    private Experiment findRecentExperiment() {
        if (recentWorkspace == null) {
            return null;
        }
        return cachedExperiments.stream()
                .filter(experiment -> experiment.getId() == recentWorkspace.experimentId())
                .findFirst().orElse(null);
    }

    private void updateRecentOverview() {
        Experiment experiment = findRecentExperiment();
        if (experiment == null) {
            overviewView.setRecentWorkspace(null, "", null);
            return;
        }
        String mode = switch (recentMode()) {
            case CHARTS -> "mode.charts";
            case PLAYBACK -> "mode.playback";
            case COMPARISON -> "mode.compare";
        };
        overviewView.setRecentWorkspace(experiment, mode, this::resumeRecentWorkspace);
    }

    private Mode recentMode() {
        try {
            return Mode.valueOf(recentWorkspace.mode());
        } catch (IllegalArgumentException ignored) {
            return Mode.CHARTS;
        }
    }

    private void resumeRecentWorkspace() {
        Experiment experiment = findRecentExperiment();
        if (experiment != null) {
            openExperimentWorkspace(experiment, recentMode(), recentWorkspace);
        }
    }

    private void clearRecentWorkspace() {
        recentWorkspace = null;
        preferences.clearRecentWorkspace(currentUser.getId());
        updateRecentOverview();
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
        experimentsLoad = UiTasks.run(experimentService::getMyExperiments, experiments -> {
            cachedExperiments = experiments;
            explorerPane.setExperiments(experiments);
            overviewView.setExperiments(experiments);
            if (recentWorkspace != null && findRecentExperiment() == null) {
                clearRecentWorkspace();
            } else {
                updateRecentOverview();
            }
            if (resumeOnFirstCatalog) {
                resumeOnFirstCatalog = false;
                if (activeWorkspace == null) {
                    resumeRecentWorkspace();
                }
            }
            for (Experiment updated : experiments) {
                ExperimentWorkspace workspace = openWorkspaces.get(updated.getId());
                if (workspace != null) {
                    workspace.updateExperiment(updated);
                }
            }
            if (commandPalette.isVisible()) {
                commandPalette.setEntries(commandEntries());
            }
            if (activeWorkspace == null) {
                statusBar.setContext(message("workspace.ready"), message("workspace.experimentCount", experiments.size()));
            }
        }, error -> {
            if (cachedExperiments.isEmpty()) {
                overviewView.showCatalogMessage("ui.couldNotLoadExperiments");
            }
            if (activeWorkspace == null) {
                statusBar.setContext(message("workspace.ready"), message("overview.failed"));
            }
            UiHelper.showError("overview.failed", () -> UiTasks.errorMessage(error));
        });
    }

    private void handleNewExperiment() {
        NewExperimentDialog.show(experimentService).ifPresent(created -> {
            refreshExperiments();
            openExperimentWorkspace(created);
        });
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
        ExperimentWorkspace context = activeWorkspace;
        UiTasks.run(() -> {
            experimentService.setExperimentArchived(target.getId(), archive);
            return null;
        }, ignored -> refreshExperiments(), error -> {
            if (context == activeWorkspace) {
                UiHelper.showError("ui.operationFailed", () -> UiTasks.errorMessage(error));
            }
        });
    }

    private void handleDeleteExperiment(Experiment target) {
        if (target == null) {
            return;
        }
        boolean confirmed = UiHelper.showConfirm(
                "ui.deleteExperiment", target::getTitle, "experiment.deleteConfirmation"
        );
        if (confirmed) {
            int experimentId = target.getId();
            ExperimentWorkspace context = activeWorkspace;
            UiTasks.run(() -> {
                experimentService.deleteExperiment(experimentId);
                return null;
            }, ignored -> {
                ExperimentWorkspace deleted = openWorkspaces.get(experimentId);
                if (deleted != null) {
                    workspaceTabs.getTabs().remove(deleted.tab);
                }
                parameterDrafts.remove(experimentId);
                refreshExperiments();
            }, error -> {
                if (context == activeWorkspace) {
                    UiHelper.showError("ui.couldNotDeleteTheExperiment", () -> UiTasks.errorMessage(error));
                }
            });
        }
    }

    private void handleRunsChanged(int experimentId) {
        refreshExperiments();
        ExperimentWorkspace workspace = openWorkspaces.get(experimentId);
        if (workspace != null) {
            workspace.refreshRuns(null);
        }
    }

    private void handleShortcut(KeyEvent e) {
        boolean paletteShortcut = e.isControlDown() && !e.isAltDown() && e.getCode() == KeyCode.P;
        if (paletteShortcut) {
            openCommandPalette(getScene() == null ? null : getScene().getFocusOwner());
            e.consume();
            return;
        }
        if (commandPalette.isVisible()) {
            commandPalette.handleKeyPressed(e);
            return;
        }
        if (e.getCode() == KeyCode.ESCAPE && focusLayout != null) {
            exitFocusMode();
            e.consume();
            return;
        }
        ExperimentWorkspace workspace = activeWorkspace;
        if (e.getCode() == KeyCode.F5 || (e.isControlDown() && e.getCode() == KeyCode.R)) {
            if (workspace != null) {
                workspace.handleRunSimulation();
            }
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.S) {
            if (workspace != null) {
                workspace.handleSaveParameters();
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
            if (workspace != null && workspace.tab.isClosable()) {
                workspaceTabs.getTabs().remove(workspace.tab);
            }
            e.consume();
        } else if (e.isControlDown() && e.getCode() == KeyCode.TAB) {
            int count = workspaceTabs.getTabs().size();
            if (count > 1) {
                int current = workspaceTabs.getSelectionModel().getSelectedIndex();
                int step = e.isShiftDown() ? -1 : 1;
                workspaceTabs.getSelectionModel().select(Math.floorMod(current + step, count));
            }
            e.consume();
        }
    }

    private ExperimentWorkspace finishSimulation(int experimentId) {
        simulations.remove(experimentId);
        ExperimentWorkspace workspace = openWorkspaces.get(experimentId);
        if (workspace != null) {
            workspace.detailPane.setRunningState(false);
            workspace.updateRunStatus();
        }
        return workspace;
    }

    private void reloadOpenWorkspace(int experimentId) {
        ExperimentWorkspace workspace = openWorkspaces.get(experimentId);
        if (workspace != null) {
            workspace.renderSelectedExperiment();
        }
    }

    private final class ExperimentWorkspace {

        private Experiment experiment;
        private final Tab tab;
        private final PlaybackPane playbackPane = new PlaybackPane();
        private final ComparisonView comparisonView = new ComparisonView(simulationRunService);
        private final RunResultPane runResultPane;
        private final RunActionsPane runActions;
        private final ExperimentDetailPane detailPane;

        private Mode preferredMode;
        private Integer preferredRunId;
        private Long lastDuration;
        private RunSelection selectedRun;
        private String selectedPermission = "NONE";
        private boolean workspaceLoaded;
        private boolean workspaceLoading;
        private boolean detailsReady;
        private boolean comparisonReady;
        private boolean runsRefreshPending;
        private boolean restoringRecent;
        private long workspaceVersion;
        private long runSelectionVersion;
        private Task<?> workspaceLoad;
        private Task<?> runsLoad;

        private ExperimentWorkspace(Experiment experiment, Mode preferredMode, RecentWorkspace restore) {
            this.experiment = experiment;
            this.preferredMode = preferredMode;
            if (restore != null) {
                preferredRunId = restore.runId();
                restoringRecent = true;
            }
            applyPlaybackDefaults();
            runResultPane = new RunResultPane();
            runActions = new RunActionsPane(simulationRunService, preferences, this::showFeedback,
                    DashboardView.this::handleRunsChanged);
            ExperimentDetailPane.Actions actions = new ExperimentDetailPane.Actions(
                    this::handleRunSimulation,
                    this::handleSaveParameters,
                    () -> handleEditExperiment(this.experiment),
                    () -> handleShareExperiment(this.experiment),
                    archive -> handleToggleArchive(this.experiment, archive),
                    () -> handleDeleteExperiment(this.experiment),
                    this::openComparison,
                    this::handleRunSelected,
                    this::handleModeChanged,
                    DashboardView.this::toggleInspector,
                    DashboardView.this::toggleFocusMode
            );
            detailPane = new ExperimentDetailPane(runResultPane, runActions, playbackPane, comparisonView, actions);
            tab = new Tab(experiment.getTitle(), detailPane);
            tab.setGraphic(UiHelper.icon(Feather.SLIDERS, 13));
            tab.setUserData(this);
        }

        private void activate() {
            detailPane.setFocusMode(focusLayout != null);
            detailPane.setInspectorVisible(inspectorVisible);
            ensureLoaded();
            if (detailsReady && preferredMode == Mode.COMPARISON && !comparisonReady) {
                openComparison();
            }
            if (lastDuration != null) {
                statusBar.setLastDuration(lastDuration);
            }
            updateVisibleRunPanels();
            updateRunStatus();
            rememberWorkspace();
        }

        private void applyPlaybackDefaults() {
            playbackPane.setDefaults(preferences.playbackSpeed(), preferences.equalAxes());
        }

        private void rememberWorkspace() {
            if (activeWorkspace != this || !workspaceLoaded) {
                return;
            }
            RecentWorkspace next = new RecentWorkspace(experiment.getId(), preferredRunId, preferredMode.name());
            if (!next.equals(recentWorkspace)) {
                recentWorkspace = next;
                preferences.saveRecentWorkspace(currentUser.getId(), next);
                updateRecentOverview();
            }
        }

        private boolean discardUnavailableResume(Throwable error) {
            if (!restoringRecent || !(error instanceof AuthorizationException || error instanceof NotFoundException)) {
                return false;
            }
            if (recentWorkspace != null && recentWorkspace.experimentId() == experiment.getId()) {
                clearRecentWorkspace();
            }
            workspaceTabs.getTabs().remove(tab);
            return true;
        }

        private void ensureLoaded() {
            if (!workspaceLoaded && !workspaceLoading) {
                renderSelectedExperiment();
            }
        }

        private boolean isOpen() {
            return openWorkspaces.get(experiment.getId()) == this;
        }

        private boolean isCurrentVersion(long version) {
            return isOpen() && workspaceVersion == version;
        }

        private void dispose() {
            rememberParameterDraft();
            resetWorkspace();
            playbackPane.clear();
        }

        private void rememberParameterDraft() {
            Map<Integer, String> draft = detailPane.getParameterDraft();
            if (!draft.isEmpty()) {
                parameterDrafts.put(experiment.getId(), draft);
            }
        }

        private void updateExperiment(Experiment updated) {
            if (updated.isArchived() != experiment.isArchived()
                    || !Objects.equals(updated.getTitle(), experiment.getTitle())
                    || !Objects.equals(updated.getDescription(), experiment.getDescription())) {
                experiment = updated;
                tab.setText(updated.getTitle());
                renderSelectedExperiment();
            }
        }

        private void showMode(Mode mode) {
            preferredMode = mode;
            if (detailsReady) {
                detailPane.showMode(mode);
            }
        }

        private void handleModeChanged() {
            preferredMode = detailPane.getMode();
            updateVisibleRunPanels();
            rememberWorkspace();
        }

        private void showFeedback(Supplier<String> message, boolean isError) {
            if (isOpen()) {
                detailPane.showFeedback(message, isError);
            }
        }

        private void resetWorkspace() {
            workspaceVersion++;
            workspaceLoaded = false;
            workspaceLoading = false;
            detailsReady = false;
            comparisonReady = false;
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
            runActions.selectRun(experiment, run);
            selectedRun = run == null ? null : new RunSelection(experiment, run);
            if (run != null) {
                preferredRunId = run.getId();
            } else if (workspaceLoaded) {
                preferredRunId = null;
            }
            updateVisibleRunPanels();
            updateRunStatus();
            rememberWorkspace();
        }

        private void updateVisibleRunPanels() {
            if (activeWorkspace != this) {
                return;
            }
            boolean chartsVisible = detailPane.isChartsMode();
            boolean playbackVisible = detailPane.isPlaybackMode();
            RunSelection selection = selectedRun;
            if (selection == null) {
                if (chartsVisible) {
                    runResultPane.showMessage(message("ui.runASimulationOrSelectARun"));
                }
                if (playbackVisible) {
                    playbackPane.clear();
                }
                if (drawerVisible) {
                    displayedDrawerRun = null;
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
            loadRunPart(selection, selection.management,
                    () -> simulationRunService.canManageRun(selection.experiment, selection.run));
            boolean loading = selection.management.isLoading() || selection.samples.isLoading()
                    || (chartsVisible && selection.metrics.isLoading()) || (drawerVisible && selection.audit.isLoading());
            runActions.setRunData(selection.samples.data != null ? selection.samples.data : List.of(),
                    Boolean.TRUE.equals(selection.management.data), loading);
        }

        private void updateCharts(RunSelection selection) {
            if (selection.chartsRendered) {
                return;
            }
            String error = selection.samples.error != null ? selection.samples.error : selection.metrics.error;
            if (error != null) {
                runResultPane.showMessage(() -> tr("workspace.loadRunError", UiTasks.translateError(error)));
                selection.chartsRendered = true;
            } else if (selection.metrics.data != null && selection.samples.data != null) {
                runResultPane.render(selection.experiment, selection.run, selection.samples.data, selection.metrics.data);
                selection.chartsRendered = true;
            } else {
                runResultPane.showMessage(message("ui.loadingRunData"));
                loadRunPart(selection, selection.metrics, () -> simulationRunService.getMetricsByRun(selection.run.getId()));
            }
        }

        private void updatePlayback(RunSelection selection) {
            if (selection.playbackRendered) {
                return;
            }
            if (selection.samples.error != null) {
                playbackPane.showMessage(() -> tr("workspace.loadRunError", UiTasks.translateError(selection.samples.error)));
                selection.playbackRendered = true;
            } else if (selection.samples.data != null) {
                playbackPane.load(selection.experiment, selection.run, selection.samples.data);
                selection.playbackRendered = true;
            } else {
                playbackPane.showMessage(message("ui.loadingRunData"));
            }
        }

        private void updateDrawer(RunSelection selection) {
            if (displayedDrawerRun == selection) {
                return;
            }
            String error = selection.samples.error != null ? selection.samples.error : selection.audit.error;
            AuditData audit = selection.audit.data;
            if (error != null) {
                bottomDrawer.showRunState(selection.experiment, selection.run,
                        () -> tr("workspace.loadDataError", UiTasks.translateError(error)));
                displayedDrawerRun = selection;
            } else if (audit != null && selection.samples.data != null) {
                bottomDrawer.setRunData(selection.experiment, selection.run, selection.samples.data, audit.snapshots(), audit.history());
                displayedDrawerRun = selection;
            } else {
                displayedDrawerRun = null;
                bottomDrawer.showRunState(selection.experiment, selection.run, message("common.loading"));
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
                if (isOpen() && selectedRun == selection) {
                    part.data = data;
                    updateVisibleRunPanels();
                    updateRunStatus();
                }
            }, error -> {
                if (isOpen() && selectedRun == selection) {
                    part.error = error.getMessage() == null ? "" : error.getMessage();
                    updateVisibleRunPanels();
                    updateRunStatus();
                }
            });
        }

        private void updateRunStatus() {
            if (activeWorkspace != this) {
                return;
            }
            if (simulations.contains(experiment.getId())) {
                statusBar.setContext(this::simulationName, message("ui.runningSimulation"));
                return;
            }
            if (selectedRun == null) {
                statusBar.setContext(this::simulationName, experiment::getTitle);
                return;
            }
            RunSelection selection = selectedRun;
            statusBar.setContext(this::simulationName, () -> {
                String status = selection.run.getStatus();
                String summary = translateCode("status", status, status);
                if (selection.samples.error != null) {
                    summary = tr("ui.couldNotLoadSamples");
                } else if ("COMPLETED".equals(status) && selection.samples.data != null) {
                    summary = tr("run.samples", selection.samples.data.size());
                }
                return selection.experiment.getTitle() + " · " + runName(selection.run) + " · " + summary;
            });
        }

        private String simulationName() {
            return translateCode("simulation", experiment.getSimulationTypeCode(), experiment.getSimulationTypeName());
        }

        private void renderSelectedExperiment() {
            rememberParameterDraft();
            resetWorkspace();
            Experiment target = experiment;
            long version = workspaceVersion;
            workspaceLoading = true;
            detailPane.showWorkspaceMessage(message("ui.loadingExperiment"));
            if (parameterWrites.contains(target.getId())) {
                return;
            }

            workspaceLoad = UiTasks.run(() -> loadExperimentDetails(target), data -> {
                if (!isCurrentVersion(version)) {
                    return;
                }
                selectedPermission = data.permission();
                Mode mode = preferredMode;
                detailPane.renderExperiment(target, selectedPermission, data.parameters());
                detailsReady = true;
                showMode(mode);
                if (!data.parameters().isEmpty() && canEditSelectedExperiment()) {
                    Map<Integer, String> draft = parameterDrafts.remove(target.getId());
                    if (draft != null) {
                        detailPane.restoreParameterDraft(draft);
                    }
                }
                detailPane.setRunningState(simulations.contains(target.getId()));
                loadRuns(preferredRunId, true);
            }, error -> {
                if (isCurrentVersion(version)) {
                    if (discardUnavailableResume(error)) {
                        return;
                    }
                    workspaceLoading = false;
                    detailPane.showWorkspaceMessage(() -> tr("workspace.loadExperimentError", UiTasks.errorMessage(error)));
                    updateRunStatus();
                }
            });
        }

        private void loadRuns(Integer selectRunId, boolean initialLoad) {
            if (runsLoad != null) {
                runsLoad.cancel(false);
            }
            int experimentId = experiment.getId();
            long version = workspaceVersion;
            long selection = runSelectionVersion;
            runsRefreshPending = false;
            runsLoad = UiTasks.run(() -> simulationRunService.getRunsByExperiment(experimentId), runs -> {
                if (!isCurrentVersion(version)) {
                    return;
                }
                if (runsRefreshPending) {
                    loadRuns(selection == runSelectionVersion ? selectRunId : null, initialLoad);
                    return;
                }
                workspaceLoading = false;
                workspaceLoaded = true;
                restoringRecent = false;
                Integer target = selection == runSelectionVersion ? selectRunId : null;
                if (target == null && selectedRun != null) {
                    target = selectedRun.run.getId();
                }
                detailPane.setRuns(runs, target);
            }, error -> {
                if (isCurrentVersion(version)) {
                    if (discardUnavailableResume(error)) {
                        return;
                    }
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
                        detailPane.showFeedback(() -> UiTasks.errorMessage(error), true);
                    }
                }
            });
        }

        private void refreshRuns(Integer selectRunId) {
            if (workspaceLoading) {
                runsRefreshPending = true;
            } else if (detailsReady) {
                loadRuns(selectRunId, false);
            }
        }

        private boolean canEditSelectedExperiment() {
            return !experiment.isArchived()
                    && ("OWNER".equals(selectedPermission) || "EDIT".equals(selectedPermission));
        }

        private boolean canStartSimulation() {
            int experimentId = experiment.getId();
            return detailsReady && !workspaceLoading && !experiment.isArchived()
                    && (canEditSelectedExperiment() || "RUN".equals(selectedPermission))
                    && !parameterWrites.contains(experimentId) && !simulations.contains(experimentId);
        }

        private void handleRunSimulation() {
            int experimentId = experiment.getId();
            if (!canStartSimulation() || !simulations.add(experimentId)) {
                return;
            }
            long version = workspaceVersion;
            long selection = runSelectionVersion;
            Runnable start = () -> executeSimulation(experimentId, version, selection);
            if (canEditSelectedExperiment()) {
                if (!saveParameters(false, start, () -> finishSimulation(experimentId))) {
                    finishSimulation(experimentId);
                    return;
                }
            } else {
                start.run();
            }
            detailPane.setRunningState(true);
            updateRunStatus();
        }

        private void executeSimulation(int experimentId, long version, long selection) {
            long startNs = System.nanoTime();
            if (isCurrentVersion(version) && selection == runSelectionVersion) {
                detailPane.clearFeedback();
                updateRunStatus();
            }
            UiTasks.run(() -> simulationRunService.executeExperiment(experimentId), run -> {
                ExperimentWorkspace opened = finishSimulation(experimentId);
                refreshExperiments();
                if (opened != null) {
                    boolean sameSelection = opened == this && isCurrentVersion(version) && selection == runSelectionVersion;
                    if (sameSelection) {
                        lastDuration = (System.nanoTime() - startNs) / 1_000_000L;
                        if (activeWorkspace == this) {
                            statusBar.setLastDuration(lastDuration);
                        }
                        detailPane.showFeedback(() -> tr("workspace.simulationComplete", runName(run)), false);
                    }
                    opened.refreshRuns(sameSelection && activeWorkspace == this ? run.getId() : null);
                }
            }, error -> {
                ExperimentWorkspace opened = finishSimulation(experimentId);
                if (opened != null) {
                    if (opened == this && isCurrentVersion(version) && selection == runSelectionVersion) {
                        detailPane.showFeedback(() -> UiTasks.errorMessage(error), true);
                    }
                    opened.refreshRuns(null);
                }
            });
        }

        private void handleSaveParameters() {
            saveParameters(true, () -> {}, () -> {});
        }

        private boolean saveParameters(boolean showSuccess, Runnable onSaved, Runnable onFailed) {
            if (!canEditSelectedExperiment() || workspaceLoading) {
                return false;
            }
            int experimentId = experiment.getId();
            if (parameterWrites.contains(experimentId)) {
                return false;
            }

            long version = workspaceVersion;
            long selection = runSelectionVersion;
            detailPane.clearFeedback();
            if (!detailPane.validateParametersForSubmission()) {
                return false;
            }
            Map<Integer, String> submittedTexts = detailPane.getParameterTexts();
            Map<Integer, Double> values = detailPane.readParameterValues();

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
                if (isCurrentVersion(version)) {
                    detailPane.markParametersSaved(submittedTexts);
                    detailPane.setSavingParameters(false);
                    if (showSuccess && selection == runSelectionVersion) {
                        detailPane.showFeedback(message("ui.parametersSaved"), false);
                    }
                } else {
                    reloadOpenWorkspace(experimentId);
                }
                onSaved.run();
            }, error -> {
                parameterWrites.remove(experimentId);
                onFailed.run();
                if (isCurrentVersion(version)) {
                    detailPane.setSavingParameters(false);
                    if (selection == runSelectionVersion) {
                        detailPane.showFeedback(() -> UiTasks.errorMessage(error), true);
                    }
                } else {
                    reloadOpenWorkspace(experimentId);
                }
            });
            return true;
        }

        private void openComparison() {
            if (activeWorkspace != this) {
                return;
            }
            comparisonReady = true;
            if (cachedExperiments.stream().anyMatch(item -> item.getId() == experiment.getId())) {
                comparisonView.setExperiments(cachedExperiments, experiment);
            } else {
                List<Experiment> choices = new ArrayList<>(cachedExperiments);
                choices.addFirst(experiment);
                comparisonView.setExperiments(choices, experiment);
            }
        }
    }
}
