package com.motuslab.ui.component;

import com.motuslab.model.RunSample;
import com.motuslab.ui.UiHelper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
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

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public class BottomDrawer extends VBox {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final TabPane tabPane = new TabPane();
    private final Tab tableTab;
    private final Tab consoleTab;

    private final TableView<RunSample> sampleTable = new TableView<>();
    private final ListView<LogEntry> consoleList = new ListView<>();
    private final Label rowCountLabel = new Label("0 örnek");

    private record LogEntry(String time, String message, boolean error) {
    }

    public BottomDrawer(Runnable onClose) {
        getStyleClass().add("ml-bottom-drawer");
        setMinHeight(120);
        setPrefHeight(210);

        // --- Üst Bar ---
        Label title = new Label("ÇIKTI & VERİ");
        title.getStyleClass().add("ml-inspector-kicker");

        rowCountLabel.getStyleClass().addAll("ml-mono", "ml-text-muted");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button clearBtn = new Button("", UiHelper.icon(Feather.TRASH_2, 13));
        clearBtn.getStyleClass().add("ml-icon-btn");
        clearBtn.setFocusTraversable(false);
        clearBtn.setTooltip(new Tooltip("Konsolu Temizle"));
        clearBtn.setOnAction(e -> consoleList.getItems().clear());

        Button closeBtn = new Button("", UiHelper.icon(Feather.X, 14));
        closeBtn.getStyleClass().add("ml-icon-btn");
        closeBtn.setFocusTraversable(false);
        closeBtn.setTooltip(new Tooltip("Paneli Gizle"));
        closeBtn.setOnAction(e -> onClose.run());

        HBox header = new HBox(8, title, rowCountLabel, spacer, clearBtn, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("ml-drawer-header");

        // --- Veri Tablosu ---
        configureSampleTable();
        tableTab = new Tab("Veri Tablosu", sampleTable);
        tableTab.setGraphic(UiHelper.icon(Feather.GRID, 12));
        tableTab.setClosable(false);

        // --- Konsol ---
        configureConsoleList();
        consoleTab = new Tab("Konsol", consoleList);
        consoleTab.setGraphic(UiHelper.icon(Feather.TERMINAL, 12));
        consoleTab.setClosable(false);

        tabPane.getTabs().addAll(tableTab, consoleTab);
        tabPane.getStyleClass().add("ml-drawer-tabs");
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        getChildren().addAll(header, tabPane);
    }

    private void configureSampleTable() {
        sampleTable.getStyleClass().add("ml-data-table");
        sampleTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        sampleTable.setPlaceholder(new Label("Görüntülenecek zaman serisi verisi yok."));

        TableColumn<RunSample, String> idxCol = textCol("#", s -> String.valueOf(s.getSampleIndex()));
        TableColumn<RunSample, String> tCol = textCol("t (s)", s -> fmt(s.getTimeSeconds()));
        TableColumn<RunSample, String> xCol = textCol("x (m)", s -> fmt(s.getPositionX()));
        TableColumn<RunSample, String> yCol = textCol("y (m)", s -> fmtNullable(s.getPositionY()));
        TableColumn<RunSample, String> vxCol = textCol("vx (m/s)", s -> fmt(s.getVelocityX()));
        TableColumn<RunSample, String> vyCol = textCol("vy (m/s)", s -> fmtNullable(s.getVelocityY()));

        sampleTable.getColumns().setAll(List.of(idxCol, tCol, xCol, yCol, vxCol, vyCol));
    }

    private void configureConsoleList() {
        consoleList.getStyleClass().add("ml-console-list");
        consoleList.setPlaceholder(new Label("Henüz konsol çıktısı yok."));
        consoleList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(LogEntry item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("ml-console-error");
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText("[" + item.time() + "] " + item.message());
                    if (item.error()) {
                        getStyleClass().add("ml-console-error");
                    }
                }
            }
        });
    }

    public void setSamples(List<RunSample> samples) {
        if (samples == null || samples.isEmpty()) {
            sampleTable.setItems(FXCollections.emptyObservableList());
            rowCountLabel.setText("0 örnek");
            return;
        }
        sampleTable.setItems(FXCollections.observableArrayList(samples));
        rowCountLabel.setText(samples.size() + " örnek");
    }

    public void log(String message, boolean isError) {
        if (message == null || message.isBlank()) {
            return;
        }
        consoleList.getItems().add(new LogEntry(LocalTime.now().format(TIME_FMT), message, isError));
        consoleList.scrollTo(consoleList.getItems().size() - 1);
    }

    public void showConsole() {
        tabPane.getSelectionModel().select(consoleTab);
    }

    public void showTable() {
        tabPane.getSelectionModel().select(tableTab);
    }

    private static TableColumn<RunSample, String> textCol(
            String title,
            java.util.function.Function<RunSample, String> mapper
    ) {
        TableColumn<RunSample, String> col = new TableColumn<>(title);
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