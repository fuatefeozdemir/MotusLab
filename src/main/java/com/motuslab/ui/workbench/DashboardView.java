package com.motuslab.ui.workbench;

import com.motuslab.model.Experiment;
import com.motuslab.model.User;
import com.motuslab.service.AdminService;
import com.motuslab.service.AppPreferences.RecentWorkspace;
import com.motuslab.service.AppPreferences;
import com.motuslab.service.ExperimentMemberService;
import com.motuslab.service.ExperimentService;
import com.motuslab.service.SimulationRunService;
import com.motuslab.ui.SettingsDialog;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import com.motuslab.ui.account.AdminDialog;
import com.motuslab.ui.account.ProfileDialog;
import com.motuslab.ui.experiment.ExperimentActions;
import com.motuslab.ui.experiment.ExperimentWorkspace.Mode;
import com.motuslab.ui.experiment.ExperimentWorkspace;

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.observe;
import static com.motuslab.ui.I18n.tr;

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
    private final ExperimentActions experimentActions;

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

    private boolean explorerVisible = true;
    private double lastExplorerDivider = DEFAULT_EXPLORER_DIVIDER;
    private boolean inspectorVisible = true;
    private boolean drawerVisible = false;
    private double lastDrawerDivider = DEFAULT_DRAWER_DIVIDER;
    private PanelLayout focusLayout;

    private List<Experiment> cachedExperiments = List.of();
    private RecentWorkspace recentWorkspace;
    private boolean resumeOnFirstCatalog;
    private Task<?> experimentsLoad;

    private final ExperimentWorkspace.Session experimentSession = new ExperimentWorkspace.Session();
    private final ExperimentWorkspace.Host workspaceHost = new ExperimentWorkspace.Host() {
        @Override
        public ExperimentWorkspace findWorkspace(int experimentId) {
            return openWorkspaces.get(experimentId);
        }

        @Override
        public boolean isActive(ExperimentWorkspace workspace) {
            return activeWorkspace == workspace;
        }

        @Override
        public boolean isDrawerVisible() {
            return drawerVisible;
        }

        @Override
        public List<Experiment> experiments() {
            return cachedExperiments;
        }

        @Override
        public void rememberRecent(RecentWorkspace recent) {
            if (!recent.equals(recentWorkspace)) {
                recentWorkspace = recent;
                preferences.saveRecentWorkspace(currentUser.getId(), recent);
                updateRecentOverview();
            }
        }

        @Override
        public void discardUnavailableResume(ExperimentWorkspace workspace) {
            if (recentWorkspace != null && recentWorkspace.experimentId() == workspace.experimentId()) {
                clearRecentWorkspace();
            }
            workspaceTabs.getTabs().remove(workspace.tab());
        }

        @Override
        public void refreshExperiments() {
            DashboardView.this.refreshExperiments();
        }
    };

    private record PanelLayout(boolean explorer, boolean inspector, boolean drawer,
                               double explorerDivider, double drawerDivider) {}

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
        experimentActions = new ExperimentActions(experimentService, memberService, () -> activeWorkspace,
                this::refreshExperiments, this::openExperimentWorkspace, this::onExperimentDeleted);

        getStyleClass().add("ml-workbench-root");

        this.activityBar = new ActivityBar(this::handleActivitySelect);
        this.rightToolBar = new RightToolBar(this::toggleInspector);
        this.bottomDrawer = new BottomDrawer(this::toggleBottomDrawer);
        this.statusBar = new StatusBar();

        this.explorerPane = new ExplorerPane(currentUser, new ExplorerPane.Actions(
                experimentActions::create,
                this::refreshExperiments,
                this::openExperimentWorkspace,
                experimentActions::edit,
                experimentActions::share,
                experimentActions::setArchived,
                experimentActions::delete
        ));

        this.overviewView = new OverviewView(
                experimentActions::create,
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
        openWorkspaces.values().forEach(workspace -> workspace.resetInspectorDivider());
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
            activeWorkspace.setInspectorVisible(inspectorVisible);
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
                workspace.setInspectorVisible(false);
            }
            setInspectorVisible(false);
            setExplorerVisible(false);
            setDrawerVisible(false);
            activityBar.setDisable(true);
            rightToolBar.setDisable(true);
            activeWorkspace.setFocusMode(true);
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
            activeWorkspace.setFocusMode(false);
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
            workspace = new ExperimentWorkspace(experiment, mode == null ? Mode.CHARTS : mode, restore,
                    experimentService, simulationRunService, memberService, preferences, experimentSession,
                    workspaceHost, bottomDrawer, statusBar,
                    new ExperimentWorkspace.Actions(experimentActions::edit, experimentActions::share,
                            experimentActions::setArchived, experimentActions::delete, this::handleRunsChanged,
                            this::toggleInspector, this::toggleFocusMode));
            openWorkspaces.put(experiment.getId(), workspace);
            workspaceTabs.getTabs().add(workspace.tab());
        } else if (mode != null) {
            workspace.showMode(mode);
        }
        workspaceTabs.getSelectionModel().select(workspace.tab());
        workspace.ensureLoaded();
    }

    private void onWorkspaceTabsChanged(ListChangeListener.Change<? extends Tab> change) {
        while (change.next()) {
            for (Tab tab : change.getRemoved()) {
                ExperimentWorkspace workspace = (ExperimentWorkspace) tab.getUserData();
                if (openWorkspaces.remove(workspace.experimentId(), workspace)) {
                    workspace.dispose();
                }
            }
        }
        syncEmptyState();
    }

    private void activateWorkspace(Tab tab) {
        if (activeWorkspace != null) {
            activeWorkspace.deactivate();
        }
        activeWorkspace = tab == null ? null : (ExperimentWorkspace) tab.getUserData();
        if (drawerVisible) {
            bottomDrawer.clear();
        }
        explorerPane.selectActiveExperiment(activeWorkspace == null ? null : activeWorkspace.experimentId());
        statusBar.clearLastDuration();

        if (activeWorkspace == null) {
            exitFocusMode();
            statusBar.setContext(message("workspace.ready"), message("workspace.experimentCount", cachedExperiments.size()));
            return;
        }
        activeWorkspace.activate(inspectorVisible, focusLayout != null);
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

    private void onExperimentDeleted(int experimentId) {
        ExperimentWorkspace deleted = openWorkspaces.get(experimentId);
        if (deleted != null) {
            workspaceTabs.getTabs().remove(deleted.tab());
        }
        experimentSession.discardDraft(experimentId);
    }

    private void handleRunsChanged(int experimentId) {
        refreshExperiments();
        ExperimentWorkspace workspace = openWorkspaces.get(experimentId);
        if (workspace != null) {
            workspace.refreshRuns();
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
            if (workspace != null && workspace.tab().isClosable()) {
                workspaceTabs.getTabs().remove(workspace.tab());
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

}
