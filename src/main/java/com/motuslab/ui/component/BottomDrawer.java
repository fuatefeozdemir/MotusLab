package com.motuslab.ui.component;

import com.motuslab.model.Experiment;
import com.motuslab.model.RunParameterSnapshot;
import com.motuslab.model.RunSample;
import com.motuslab.model.RunStatusHistory;
import com.motuslab.model.SimulationRun;
import com.motuslab.ui.UiHelper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public class BottomDrawer extends VBox {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    private final TableView<RunSample> sampleTable = new TableView<>();
    private final TableView<RunParameterSnapshot> snapshotTable = new TableView<>();
    private final TableView<RunStatusHistory> historyTable = new TableView<>();
    private final Label runContextLabel = new Label("Çalıştırma seçilmedi");

    public BottomDrawer(Runnable onClose) {
        getStyleClass().addAll("ml-island", "ml-bottom-drawer");
        setMinHeight(140);
        setPrefHeight(220);

        // --- Standart Panel Başlığı ---
        Label title = new Label("VERİ & DENETİM");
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
        closeBtn.setTooltip(new Tooltip("Paneli Gizle (Ctrl+J)"));
        closeBtn.setOnAction(e -> onClose.run());

        HBox header = new HBox(8, title, runContextLabel, spacer, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("ml-panel-header");

        configureSampleTable();
        configureSnapshotTable();
        configureHistoryTable();

        Tab samplesTab = new Tab("Ham Veri", sampleTable);
        samplesTab.setGraphic(UiHelper.icon(Feather.GRID, 12));
        samplesTab.setClosable(false);

        Tab snapshotTab = new Tab("Parametre Snapshot", snapshotTable);
        snapshotTab.setGraphic(UiHelper.icon(Feather.SLIDERS, 12));
        snapshotTab.setClosable(false);

        Tab historyTab = new Tab("Durum Geçmişi", historyTable);
        historyTab.setGraphic(UiHelper.icon(Feather.ACTIVITY, 12));
        historyTab.setClosable(false);

        TabPane tabPane = new TabPane(samplesTab, snapshotTab, historyTab);
        tabPane.getStyleClass().add("ml-drawer-tabs");
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        getChildren().addAll(header, tabPane);
    }

    private void configureSampleTable() {
        sampleTable.getStyleClass().add("ml-data-table");
        sampleTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        sampleTable.setPlaceholder(new Label("Görüntülenecek zaman serisi verisi yok."));

        sampleTable.getColumns().setAll(List.of(
                textCol("#", s -> String.valueOf(s.getSampleIndex())),
                textCol("t (s)", s -> fmt(s.getTimeSeconds())),
                textCol("x (m)", s -> fmt(s.getPositionX())),
                textCol("y (m)", s -> fmtNullable(s.getPositionY())),
                textCol("vx (m/s)", s -> fmt(s.getVelocityX())),
                textCol("vy (m/s)", s -> fmtNullable(s.getVelocityY()))
        ));
    }

    private void configureSnapshotTable() {
        snapshotTable.getStyleClass().add("ml-data-table");
        snapshotTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        snapshotTable.setPlaceholder(new Label("Seçili çalıştırmaya ait parametre snapshot'ı yok."));

        snapshotTable.getColumns().setAll(List.of(
                textCol("Parametre", RunParameterSnapshot::getParameterName),
                textCol("Değer", s -> fmt(s.getValue())),
                textCol("Birim", s -> s.getUnit() != null && !s.getUnit().isBlank() ? s.getUnit() : "—")
        ));
    }

    private void configureHistoryTable() {
        historyTable.getStyleClass().add("ml-data-table");
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        historyTable.setPlaceholder(new Label("Durum geçişi kaydı yok."));

        historyTable.getColumns().setAll(List.of(
                textCol("Zaman", h -> h.getChangedAt() != null ? h.getChangedAt().format(DATE_FMT) : "—"),
                textCol("Önceki Durum", h -> h.getOldStatus() != null ? h.getOldStatus() : "—"),
                textCol("Yeni Durum", RunStatusHistory::getNewStatus)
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
        setRunContext(experiment, run, samples.size() + " örnek");
    }

    public void showRunState(Experiment experiment, SimulationRun run, String state) {
        clearTables();
        setRunContext(experiment, run, state);
    }

    public void clear() {
        clearTables();
        runContextLabel.setText("Çalıştırma seçilmedi");
    }

    private void clearTables() {
        sampleTable.setItems(FXCollections.emptyObservableList());
        snapshotTable.setItems(FXCollections.emptyObservableList());
        historyTable.setItems(FXCollections.emptyObservableList());
    }

    private void setRunContext(Experiment experiment, SimulationRun run, String suffix) {
        runContextLabel.setText(experiment.getTitle() + " · " + run.getDisplayName() + " · " + suffix);
    }

    private static <T> TableColumn<T, String> textCol(String title, Function<T, String> mapper) {
        TableColumn<T, String> col = new TableColumn<>(title);
        col.setCellValueFactory(cell -> new ReadOnlyStringWrapper(mapper.apply(cell.getValue())));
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
