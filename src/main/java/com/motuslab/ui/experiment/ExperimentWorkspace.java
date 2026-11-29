package com.motuslab.ui.experiment;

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
import com.motuslab.service.AppPreferences.RecentWorkspace;
import com.motuslab.service.AppPreferences;
import com.motuslab.service.ExperimentMemberService;
import com.motuslab.service.ExperimentMemberService.ExperimentAccess;
import com.motuslab.service.ExperimentService;
import com.motuslab.service.SimulationRunService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import com.motuslab.ui.experiment.ExperimentWorkspace.Mode;
import com.motuslab.ui.workbench.BottomDrawer;
import com.motuslab.ui.workbench.StatusBar;

import javafx.concurrent.Task;
import javafx.scene.control.Tab;

import org.kordamp.ikonli.feather.Feather;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.runName;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

public final class ExperimentWorkspace {

    public enum Mode { CHARTS, PLAYBACK, COMPARISON }

    public interface Host {
        ExperimentWorkspace findWorkspace(int experimentId);
        boolean isActive(ExperimentWorkspace workspace);
        boolean isDrawerVisible();
        List<Experiment> experiments();
        void rememberRecent(RecentWorkspace recent);
        void discardUnavailableResume(ExperimentWorkspace workspace);
        void refreshExperiments();
    }

    public record Actions(Consumer<Experiment> edit, Consumer<Experiment> share,
                          BiConsumer<Experiment, Boolean> archive, Consumer<Experiment> delete,
                          IntConsumer runsChanged, Runnable toggleInspector, Runnable toggleFocusMode) {}

    /** State that must survive closing and reopening a tab in the same workbench. */
    public static final class Session {
        private final Map<Integer, Map<Integer, String>> parameterDrafts = new HashMap<>();
        private final Set<Integer> parameterWrites = new HashSet<>();
        private final Set<Integer> simulations = new HashSet<>();

        public void discardDraft(int experimentId) {
            parameterDrafts.remove(experimentId);
        }
    }

    private final ExperimentService experimentService;
    private final SimulationRunService simulationRunService;
    private final ExperimentMemberService memberService;
    private final AppPreferences preferences;
    private final Session session;
    private final Host host;
    private final BottomDrawer bottomDrawer;
    private final StatusBar statusBar;

    private record ExperimentDetails(ExperimentAccess access, List<ExperimentParameter> parameters) {}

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
        private boolean drawerRendered;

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

    private Experiment experiment;
    private final Tab tab;
    private final PlaybackPane playbackPane = new PlaybackPane();
    private final ComparisonView comparisonView;
    private final RunResultPane runResultPane;
    private final RunActionsPane runActions;
    private final ExperimentDetailPane detailPane;

    private Mode preferredMode;
    private Integer preferredRunId;
    private Long lastDuration;
    private RunSelection selectedRun;
    private String selectedPermission = "NONE";
    private boolean selectedRunAllowed;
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

    public ExperimentWorkspace(Experiment experiment, Mode preferredMode, RecentWorkspace restore,
                               ExperimentService experimentService, SimulationRunService simulationRunService,
                               ExperimentMemberService memberService, AppPreferences preferences,
                               Session session, Host host, BottomDrawer bottomDrawer, StatusBar statusBar,
                               Actions workspaceActions) {
        this.experimentService = experimentService;
        this.simulationRunService = simulationRunService;
        this.memberService = memberService;
        this.preferences = preferences;
        this.session = session;
        this.host = host;
        this.bottomDrawer = bottomDrawer;
        this.statusBar = statusBar;
        comparisonView = new ComparisonView(simulationRunService);
        this.experiment = experiment;
        this.preferredMode = preferredMode;
        if (restore != null) {
            preferredRunId = restore.runId();
            restoringRecent = true;
        }
        applyPlaybackDefaults();
        runResultPane = new RunResultPane();
        runActions = new RunActionsPane(simulationRunService, preferences, this::showFeedback,
                workspaceActions.runsChanged());
        ExperimentDetailPane.Actions actions = new ExperimentDetailPane.Actions(
                this::handleRunSimulation,
                this::handleSaveParameters,
                () -> workspaceActions.edit().accept(this.experiment),
                () -> workspaceActions.share().accept(this.experiment),
                archive -> workspaceActions.archive().accept(this.experiment, archive),
                () -> workspaceActions.delete().accept(this.experiment),
                this::openComparison,
                this::handleRunSelected,
                this::handleModeChanged,
                workspaceActions.toggleInspector(),
                workspaceActions.toggleFocusMode()
        );
        detailPane = new ExperimentDetailPane(runResultPane, runActions, playbackPane, comparisonView, actions);
        tab = new Tab(experiment.getTitle(), detailPane);
        tab.setGraphic(UiHelper.icon(Feather.SLIDERS, 13));
        tab.setUserData(this);
    }

    public int experimentId() {
        return experiment.getId();
    }

    public Tab tab() {
        return tab;
    }

    public void deactivate() {
        playbackPane.stop();
    }

    public void setInspectorVisible(boolean visible) {
        detailPane.setInspectorVisible(visible);
    }

    public void resetInspectorDivider() {
        detailPane.resetInspectorDivider();
    }

    public void setFocusMode(boolean focused) {
        detailPane.setFocusMode(focused);
    }

    public void activate(boolean inspectorVisible, boolean focusMode) {
        setFocusMode(focusMode);
        setInspectorVisible(inspectorVisible);
        if (selectedRun != null) {
            selectedRun.drawerRendered = false;
        }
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

    public void applyPlaybackDefaults() {
        playbackPane.setDefaults(preferences.playbackSpeed(), preferences.equalAxes());
    }

    private void rememberWorkspace() {
        if (!host.isActive(this) || !workspaceLoaded) {
            return;
        }
        host.rememberRecent(new RecentWorkspace(experiment.getId(), preferredRunId, preferredMode.name()));
    }

    private boolean discardUnavailableResume(Throwable error) {
        if (!restoringRecent || !(error instanceof AuthorizationException || error instanceof NotFoundException)) {
            return false;
        }
        host.discardUnavailableResume(this);
        return true;
    }

    public void ensureLoaded() {
        if (!workspaceLoaded && !workspaceLoading) {
            renderSelectedExperiment();
        }
    }

    private boolean isOpen() {
        return host.findWorkspace(experiment.getId()) == this;
    }

    private boolean isCurrentVersion(long version) {
        return isOpen() && workspaceVersion == version;
    }

    public void dispose() {
        rememberParameterDraft();
        resetWorkspace();
        playbackPane.clear();
    }

    private void rememberParameterDraft() {
        Map<Integer, String> draft = detailPane.getParameterDraft();
        if (!draft.isEmpty()) {
            session.parameterDrafts.put(experiment.getId(), draft);
        }
    }

    public void updateExperiment(Experiment updated) {
        if (updated.isArchived() != experiment.isArchived()
                || !Objects.equals(updated.getTitle(), experiment.getTitle())
                || !Objects.equals(updated.getDescription(), experiment.getDescription())) {
            experiment = updated;
            tab.setText(updated.getTitle());
            renderSelectedExperiment();
        }
    }

    public void showMode(Mode mode) {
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
        selectedRunAllowed = false;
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

    public void updateVisibleRunPanels() {
        if (!host.isActive(this)) {
            return;
        }
        boolean chartsVisible = detailPane.isChartsMode();
        boolean playbackVisible = detailPane.isPlaybackMode();
        boolean drawerVisible = host.isDrawerVisible();
        RunSelection selection = selectedRun;
        if (selection == null) {
            if (chartsVisible) {
                runResultPane.showMessage(message("ui.runASimulationOrSelectARun"));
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
        if (selection.drawerRendered) {
            return;
        }
        String error = selection.samples.error != null ? selection.samples.error : selection.audit.error;
        AuditData audit = selection.audit.data;
        if (error != null) {
            bottomDrawer.showRunState(selection.experiment, selection.run,
                    () -> tr("workspace.loadDataError", UiTasks.translateError(error)));
            selection.drawerRendered = true;
        } else if (audit != null && selection.samples.data != null) {
            bottomDrawer.setRunData(selection.experiment, selection.run, selection.samples.data, audit.snapshots(), audit.history());
            selection.drawerRendered = true;
        } else {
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
        if (!host.isActive(this)) {
            return;
        }
        if (session.simulations.contains(experiment.getId())) {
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
        if (session.parameterWrites.contains(target.getId())) {
            return;
        }

        workspaceLoad = UiTasks.run(() -> loadExperimentDetails(target), data -> {
            if (!isCurrentVersion(version)) {
                return;
            }
            selectedPermission = data.access().effectivePermission();
            selectedRunAllowed = data.access().canRun();
            Mode mode = preferredMode;
            detailPane.renderExperiment(target, selectedPermission, selectedRunAllowed, data.parameters());
            detailsReady = true;
            showMode(mode);
            if (!data.parameters().isEmpty() && canEditSelectedExperiment()) {
                Map<Integer, String> draft = session.parameterDrafts.remove(target.getId());
                if (draft != null) {
                    detailPane.restoreParameterDraft(draft);
                }
            }
            detailPane.setRunningState(session.simulations.contains(target.getId()));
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

    public void refreshRuns() {
        refreshRuns(null);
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

    public boolean canStartSimulation() {
        int experimentId = experiment.getId();
        return detailsReady && !workspaceLoading && !experiment.isArchived()
                && selectedRunAllowed
                && !session.parameterWrites.contains(experimentId) && !session.simulations.contains(experimentId);
    }

    public void handleRunSimulation() {
        int experimentId = experiment.getId();
        if (!canStartSimulation() || !session.simulations.add(experimentId)) {
            return;
        }
        long version = workspaceVersion;
        long selection = runSelectionVersion;
        Runnable start = () -> executeSimulation(experimentId, version, selection);
        if (canEditSelectedExperiment()) {
            if (!saveParameters(true, start, () -> finishSimulation(experimentId))) {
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
            host.refreshExperiments();
            if (opened != null) {
                boolean sameSelection = opened == this && isCurrentVersion(version) && selection == runSelectionVersion;
                if (sameSelection) {
                    lastDuration = (System.nanoTime() - startNs) / 1_000_000L;
                    if (host.isActive(this)) {
                        statusBar.setLastDuration(lastDuration);
                    }
                    detailPane.showFeedback(() -> tr("workspace.simulationComplete", runName(run)), false);
                }
                opened.refreshRuns(sameSelection && host.isActive(this) ? run.getId() : null);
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

    public void handleSaveParameters() {
        saveParameters(false, () -> {}, () -> {});
    }

    private boolean saveParameters(boolean forRun, Runnable onSaved, Runnable onFailed) {
        if (!canEditSelectedExperiment() || workspaceLoading) {
            return false;
        }
        int experimentId = experiment.getId();
        if (session.parameterWrites.contains(experimentId)) {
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

        session.parameterWrites.add(experimentId);
        detailPane.setSavingParameters(true);
        UiTasks.run(() -> {
            if (forRun) {
                experimentService.updateExperimentParametersForRun(experimentId, values);
            } else {
                experimentService.updateExperimentParameters(experimentId, values);
            }
            return null;
        }, ignored -> {
            session.parameterWrites.remove(experimentId);
            Map<Integer, String> draft = session.parameterDrafts.get(experimentId);
            if (draft != null) {
                draft.entrySet().removeIf(entry -> Objects.equals(submittedTexts.get(entry.getKey()), entry.getValue()));
                if (draft.isEmpty()) {
                    session.parameterDrafts.remove(experimentId);
                }
            }
            if (isCurrentVersion(version)) {
                detailPane.markParametersSaved(submittedTexts);
                detailPane.setSavingParameters(false);
                if (!forRun && selection == runSelectionVersion) {
                    detailPane.showFeedback(message("ui.parametersSaved"), false);
                }
            } else {
                reloadOpenWorkspace(experimentId);
            }
            onSaved.run();
        }, error -> {
            session.parameterWrites.remove(experimentId);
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
        if (!host.isActive(this)) {
            return;
        }
        comparisonReady = true;
        List<Experiment> experiments = host.experiments();
        if (experiments.stream().anyMatch(item -> item.getId() == experiment.getId())) {
            comparisonView.setExperiments(experiments, experiment);
        } else {
            List<Experiment> choices = new ArrayList<>(experiments);
            choices.addFirst(experiment);
            comparisonView.setExperiments(choices, experiment);
        }
    }

    private ExperimentDetails loadExperimentDetails(Experiment experiment) {
        ExperimentAccess access;
        try {
            access = memberService.getAccess(experiment);
        } catch (MotusLabException ex) {
            access = new ExperimentAccess("VIEW", false);
        }
        return new ExperimentDetails(access, experimentService.getExperimentParameters(experiment.getId()));
    }

    private ExperimentWorkspace finishSimulation(int experimentId) {
        session.simulations.remove(experimentId);
        ExperimentWorkspace workspace = host.findWorkspace(experimentId);
        if (workspace != null) {
            workspace.detailPane.setRunningState(false);
            workspace.updateRunStatus();
        }
        return workspace;
    }

    private void reloadOpenWorkspace(int experimentId) {
        ExperimentWorkspace workspace = host.findWorkspace(experimentId);
        if (workspace != null) {
            workspace.renderSelectedExperiment();
        }
    }

}
