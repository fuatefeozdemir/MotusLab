package com.motuslab.ui.component;

import com.motuslab.model.Experiment;
import com.motuslab.model.RunMetric;
import com.motuslab.model.RunSample;
import com.motuslab.model.SimulationRun;
import com.motuslab.service.AppPreferences;
import com.motuslab.service.CsvExportService;
import com.motuslab.service.SimulationRunService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import com.motuslab.ui.dialog.EditRunDialog;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import org.kordamp.ikonli.feather.Feather;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.runName;
import static com.motuslab.ui.I18n.tr;

public final class RunActionsPane extends HBox {

    private record Selection(Experiment experiment, SimulationRun run) {}

    private final SimulationRunService runService;
    private final AppPreferences preferences;
    private final CsvExportService csvService = new CsvExportService();
    private final BiConsumer<Supplier<String>, Boolean> feedbackHandler;
    private final IntConsumer onRunsChanged;
    private final Button csvButton = new Button("CSV", UiHelper.icon(Feather.DOWNLOAD, 13));
    private final MenuButton moreButton = new MenuButton("", UiHelper.icon(Feather.MORE_HORIZONTAL, 14));
    private final Set<Integer> exporting = new HashSet<>();
    private final Set<Integer> deleting = new HashSet<>();
    private Selection selection;
    private List<RunSample> samples = List.of();
    private boolean canManage;
    private boolean loading;

    public RunActionsPane(SimulationRunService runService, AppPreferences preferences,
                          BiConsumer<Supplier<String>, Boolean> feedbackHandler,
                          IntConsumer onRunsChanged) {
        super(6);
        this.runService = runService;
        this.preferences = preferences;
        this.feedbackHandler = feedbackHandler;
        this.onRunsChanged = onRunsChanged;
        setAlignment(Pos.CENTER_LEFT);

        csvButton.getStyleClass().add("ml-btn-secondary");
        csvButton.setGraphicTextGap(5);
        csvButton.setTooltip(localized(new Tooltip(), "ui.exportAsCsv"));
        csvButton.setOnAction(event -> chooseCsvFile());

        MenuItem edit = localized(new MenuItem("", UiHelper.icon(Feather.EDIT_2, 14)), "ui.editRunNameNotes");
        edit.setOnAction(event -> editRun());
        MenuItem delete = localized(new MenuItem("", UiHelper.icon(Feather.TRASH_2, 14, "ml-icon-danger")), "ui.deleteRun");
        delete.setOnAction(event -> deleteRun());
        moreButton.getItems().setAll(edit, delete);
        moreButton.getStyleClass().add("ml-btn-secondary");
        bind(moreButton.accessibleTextProperty(), "ui.runActions");
        moreButton.setTooltip(localized(new Tooltip(), "ui.runActions"));

        getChildren().addAll(csvButton, moreButton);
        updateButtons();
    }

    public void selectRun(Experiment experiment, SimulationRun run) {
        selection = run == null ? null : new Selection(experiment, run);
        setRunData(List.of(), false, run != null);
    }

    public void setRunData(List<RunSample> samples, boolean canManage, boolean loading) {
        this.samples = samples;
        this.canManage = canManage;
        this.loading = loading;
        updateButtons();
    }

    private void updateButtons() {
        if (selection == null) {
            csvButton.setDisable(true);
            moreButton.setDisable(true);
            moreButton.hide();
            return;
        }
        SimulationRun run = selection.run();
        boolean unavailable = loading || deleting.contains(run.getId());
        csvButton.setDisable(unavailable || exporting.contains(run.getId()) || !"COMPLETED".equals(run.getStatus()));
        moreButton.setDisable(unavailable || !canManage);
        if (moreButton.isDisabled()) {
            moreButton.hide();
        }
    }

    private void chooseCsvFile() {
        Selection target = selection;
        if (target == null || csvButton.isDisabled()) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(tr("ui.exportAsCsv"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(tr("ui.csvFiles"), "*.csv"));
        chooser.setInitialFileName("motuslab_run_" + target.run().getRunNumber() + ".csv");
        chooser.setInitialDirectory(preferences.csvFolder());
        File file = chooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
        if (file != null && selection == target && !csvButton.isDisabled()) {
            exportCsv(file, target, samples);
        }
    }

    private void exportCsv(File file, Selection target, List<RunSample> cachedSamples) {
        SimulationRun run = target.run();
        int runId = run.getId();
        exporting.add(runId);
        updateButtons();
        UiTasks.run(() -> {
            List<RunMetric> metrics = runService.getMetricsByRun(runId);
            List<RunSample> exportSamples = cachedSamples.isEmpty() ? runService.getSamplesByRun(runId) : cachedSamples;
            csvService.exportRunToCsv(file.toPath(), target.experiment().getTitle(), run, metrics, exportSamples);
            return file.getName();
        }, name -> {
            exporting.remove(runId);
            updateButtons();
            preferences.saveCsvFolder(file.getAbsoluteFile().getParentFile());
            showFeedback(target, message("run.exported", name), false);
        }, error -> {
            exporting.remove(runId);
            updateButtons();
            showFeedback(target, () -> UiTasks.errorMessage(error), true);
        });
    }

    private void editRun() {
        Selection target = selection;
        if (target != null && !moreButton.isDisabled() && EditRunDialog.show(target.run(), runService)) {
            showFeedback(target, message("ui.runDetailsUpdated"), false);
            onRunsChanged.accept(target.experiment().getId());
        }
    }

    private void deleteRun() {
        Selection target = selection;
        if (target == null || moreButton.isDisabled()) {
            return;
        }
        boolean confirmed = UiHelper.showConfirm("ui.deleteRun", () -> runName(target.run()),
                "run.deleteConfirmation");
        if (!confirmed || selection != target || moreButton.isDisabled()) {
            return;
        }

        int runId = target.run().getId();
        deleting.add(runId);
        updateButtons();
        UiTasks.run(() -> {
            runService.deleteRun(runId);
            return null;
        }, ignored -> {
            deleting.remove(runId);
            if (selection != null && selection.run().getId() == runId) {
                showFeedback(target, message("ui.runDeleted"), false);
                selectRun(null, null);
            }
            updateButtons();
            onRunsChanged.accept(target.experiment().getId());
        }, error -> {
            deleting.remove(runId);
            updateButtons();
            showFeedback(target, () -> UiTasks.errorMessage(error), true);
        });
    }

    private void showFeedback(Selection target, Supplier<String> message, boolean isError) {
        if (selection == target) {
            feedbackHandler.accept(message, isError);
        }
    }
}
