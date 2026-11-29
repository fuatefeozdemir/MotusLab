package com.motuslab.ui.workbench;

import com.motuslab.model.Experiment;
import com.motuslab.model.RunParameterSnapshot;
import com.motuslab.model.RunSample;
import com.motuslab.model.RunStatusHistory;
import com.motuslab.model.SimulationRun;
import com.motuslab.ui.UiHelper;

import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import org.kordamp.ikonli.feather.Feather;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.dateFormat;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.runName;
import static com.motuslab.ui.I18n.textBinding;
import static com.motuslab.ui.I18n.translateCode;

public class BottomDrawer extends VBox {


    private final TableView<RunSample> sampleTable = new TableView<>();
    private final TableView<RunParameterSnapshot> snapshotTable = new TableView<>();
    private final TableView<RunStatusHistory> historyTable = new TableView<>();
    private final Label runContextLabel = localized(new Label(), "run.none");
    private final Label emptySamples = localized(new Label(), "ui.noTimeseriesDataToDisplay");
    private final VBox failedSamples = new VBox(4);

    public BottomDrawer(Runnable onClose) {
        getStyleClass().addAll("ml-island", "ml-bottom-drawer");
        setMinHeight(140);
        setPrefHeight(220);

        // --- Standart Panel Başlığı ---
        Label title = localized(new Label(), "ui.dataAudit");
        title.getStyleClass().add("ml-inspector-kicker");

        runContextLabel.getStyleClass().addAll("ml-mono", "ml-text-muted");
        runContextLabel.setMinWidth(0);
        Tooltip contextTooltip = new Tooltip();
        contextTooltip.textProperty().bind(runContextLabel.textProperty());
        runContextLabel.setTooltip(contextTooltip);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button closeBtn = new Button("", UiHelper.icon(Feather.X, 14));
        closeBtn.getStyleClass().add("ml-icon-btn");
        closeBtn.setFocusTraversable(false);
        closeBtn.setTooltip(localized(new Tooltip(), "ui.hidePanelCtrlj"));
        closeBtn.setOnAction(e -> onClose.run());

        HBox header = new HBox(8, title, runContextLabel, spacer, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("ml-panel-header");

        configureSampleTable();
        configureSnapshotTable();
        configureHistoryTable();

        Tab samplesTab = localized(new Tab("", sampleTable), "ui.rawData");
        samplesTab.setGraphic(UiHelper.icon(Feather.GRID, 12));
        samplesTab.setClosable(false);

        Tab snapshotTab = localized(new Tab("", snapshotTable), "ui.parameterSnapshot");
        snapshotTab.setGraphic(UiHelper.icon(Feather.SLIDERS, 12));
        snapshotTab.setClosable(false);

        Tab historyTab = localized(new Tab("", historyTable), "ui.statusHistory");
        historyTab.setGraphic(UiHelper.icon(Feather.ACTIVITY, 12));
        historyTab.setClosable(false);

        TabPane tabPane = new TabPane(samplesTab, snapshotTab, historyTab);
        tabPane.getStyleClass().add("ml-drawer-tabs");
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        Label failedMessage = localized(new Label(), "ui.noTimeseriesDataWasGeneratedBecauseThe");
        failedMessage.setWrapText(true);
        Hyperlink showHistory = localized(new Hyperlink(), "ui.openStatusHistory");
        showHistory.setOnAction(event -> {
            tabPane.getSelectionModel().select(historyTab);
            historyTable.requestFocus();
        });
        failedSamples.setAlignment(Pos.CENTER);
        failedSamples.getChildren().setAll(failedMessage, showHistory);

        enableRowCopy(sampleTable);
        enableRowCopy(snapshotTable);
        enableRowCopy(historyTable);
        getChildren().addAll(header, tabPane);
    }

    private void configureSampleTable() {
        sampleTable.getStyleClass().add("ml-data-table");
        sampleTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        sampleTable.setPlaceholder(emptySamples);

        sampleTable.getColumns().setAll(List.of(
                numberCol("#", s -> String.valueOf(s.getSampleIndex())),
                numberCol("t (s)", s -> fmt(s.getTimeSeconds())),
                numberCol("x (m)", s -> fmt(s.getPositionX())),
                numberCol("y (m)", s -> fmtNullable(s.getPositionY())),
                numberCol("vx (m/s)", s -> fmt(s.getVelocityX())),
                numberCol("vy (m/s)", s -> fmtNullable(s.getVelocityY()))
        ));
    }

    private void configureSnapshotTable() {
        snapshotTable.getStyleClass().add("ml-data-table");
        snapshotTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        snapshotTable.setPlaceholder(localized(new Label(), "ui.thisRunHasNoParameterSnapshot"));

        snapshotTable.getColumns().setAll(List.of(
                localized(textCol("", (RunParameterSnapshot s) -> translateCode("parameter", s.getParameterCode(), s.getParameterName())), "ui.parameter"),
                localized(numberCol("", (RunParameterSnapshot s) -> fmt(s.getValue())), "ui.value"),
                localized(textCol("", (RunParameterSnapshot s) -> s.getUnit() != null && !s.getUnit().isBlank() ? s.getUnit() : "—"), "ui.unit")
        ));
    }

    private void configureHistoryTable() {
        historyTable.getStyleClass().add("ml-data-table");
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        historyTable.setPlaceholder(localized(new Label(), "ui.noStatusTransitionsRecorded"));

        historyTable.getColumns().setAll(List.of(
                localized(textCol("", (RunStatusHistory h) -> h.getChangedAt() != null ? h.getChangedAt().format(dateFormat("date.seconds")) : "—"), "ui.time"),
                localized(textCol("", (RunStatusHistory h) -> translateCode("status", h.getOldStatus(), h.getOldStatus() == null ? "—" : h.getOldStatus())), "ui.previousStatus"),
                localized(textCol("", (RunStatusHistory h) -> translateCode("status", h.getNewStatus(), h.getNewStatus())), "ui.newStatus")
        ));
    }

    public void setRunData(
            Experiment experiment,
            SimulationRun run,
            List<RunSample> samples,
            List<RunParameterSnapshot> snapshots,
            List<RunStatusHistory> history
    ) {
        sampleTable.setItems(FXCollections.observableArrayList(samples));
        snapshotTable.setItems(FXCollections.observableArrayList(snapshots));
        historyTable.setItems(FXCollections.observableArrayList(history));
        setRunContext(experiment, run, message("run.samples", samples.size()));
    }

    public void showRunState(Experiment experiment, SimulationRun run, Supplier<String> state) {
        clearTables();
        setRunContext(experiment, run, state);
    }

    public void clear() {
        clearTables();
        sampleTable.setPlaceholder(emptySamples);
        bind(runContextLabel.textProperty(), "run.none");
    }

    private void clearTables() {
        sampleTable.setItems(FXCollections.emptyObservableList());
        snapshotTable.setItems(FXCollections.emptyObservableList());
        historyTable.setItems(FXCollections.emptyObservableList());
    }

    private void setRunContext(Experiment experiment, SimulationRun run, Supplier<String> suffix) {
        sampleTable.setPlaceholder("FAILED".equals(run.getStatus()) ? failedSamples : emptySamples);
        bind(runContextLabel.textProperty(), () -> experiment.getTitle() + " · " + runName(run) + " · " + suffix.get());
    }

    private static <T> void enableRowCopy(TableView<T> table) {
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() != KeyCode.C || !event.isShortcutDown()
                    || table.getSelectionModel().getSelectedIndices().isEmpty()) {
                return;
            }
            ClipboardContent content = new ClipboardContent();
            content.putString(selectedRowsAsTsv(table));
            Clipboard.getSystemClipboard().setContent(content);
            event.consume();
        });
    }

    private static <T> String selectedRowsAsTsv(TableView<T> table) {
        return table.getSelectionModel().getSelectedIndices().stream().sorted()
                .map(row -> table.getVisibleLeafColumns().stream()
                        .map(column -> copyCell(column.getCellData(row)))
                        .collect(Collectors.joining("\t")))
                .collect(Collectors.joining(System.lineSeparator()));
    }

    private static String copyCell(Object value) {
        return value == null ? "" : value.toString().replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }

    private static <T> TableColumn<T, String> numberCol(String title, Function<T, String> mapper) {
        TableColumn<T, String> column = textCol(title, mapper);
        column.getStyleClass().add("ml-number-cell");
        return column;
    }

    private static <T> TableColumn<T, String> textCol(String title, Function<T, String> mapper) {
        TableColumn<T, String> col = new TableColumn<>(title);
        col.setCellValueFactory(cell -> textBinding(() -> mapper.apply(cell.getValue())));
        col.setSortable(false);
        return col;
    }

    private static String fmt(double val) {
        return String.format(Locale.US, "%.4f", val);
    }

    private static String fmtNullable(Double val) {
        return val != null ? String.format(Locale.US, "%.4f", val) : "—";
    }
}
