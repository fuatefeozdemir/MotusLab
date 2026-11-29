package com.motuslab.ui.component;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;

public final class CommandPalette extends StackPane {

    public record Entry(String title, String category, Runnable action) {}

    private final TextField search = new TextField();
    private final ListView<Entry> results = new ListView<>();
    private List<Entry> entries = List.of();
    private Node previousFocus;

    public CommandPalette() {
        setManaged(false);
        setVisible(false);
        setAlignment(Pos.TOP_CENTER);
        setViewOrder(-1);

        Region backdrop = new Region();
        backdrop.getStyleClass().add("ml-palette-backdrop");
        backdrop.setOnMouseClicked(event -> close());

        bind(search.promptTextProperty(), "ui.searchExperimentsOrCommands");
        bind(search.accessibleTextProperty(), "palette.searchAccessible");
        search.textProperty().addListener((obs, oldText, newText) -> filterResults());
        results.setFocusTraversable(false);
        results.setFixedCellSize(34);
        results.setPlaceholder(localized(new Label(), "ui.noResultsFound"));
        results.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Entry entry, boolean empty) {
                super.updateItem(entry, empty);
                if (empty || entry == null) {
                    setGraphic(null);
                    setAccessibleText(null);
                    return;
                }
                Label title = new Label(entry.title());
                title.setMinWidth(0);
                title.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(title, Priority.ALWAYS);
                Label category = new Label(entry.category());
                category.getStyleClass().add("ml-text-muted");
                HBox row = new HBox(12, title, category);
                row.setAlignment(Pos.CENTER_LEFT);
                setGraphic(row);
                setAccessibleText(entry.title() + " · " + entry.category());
            }
        });
        results.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.isStillSincePress()
                    && event.getTarget() instanceof Node node) {
                for (Node item = node; item != null && item != results; item = item.getParent()) {
                    if (item instanceof ListCell<?> cell && cell.getItem() instanceof Entry entry) {
                        run(entry);
                        return;
                    }
                }
            }
        });

        Label shortcuts = localized(new Label(), "ui.selectEnterApplyEscClose");
        shortcuts.getStyleClass().addAll("ml-mono", "ml-text-muted");
        VBox card = new VBox(8, search, results, shortcuts);
        card.getStyleClass().add("ml-command-palette");
        card.setMaxSize(460, Region.USE_PREF_SIZE);
        StackPane.setMargin(card, new Insets(22, 16, 0, 16));
        getChildren().addAll(backdrop, card);
    }

    public void show(List<Entry> entries, Node returnFocus) {
        previousFocus = returnFocus;
        search.clear();
        setEntries(entries);
        setVisible(true);
        search.requestFocus();
    }

    public void setEntries(List<Entry> entries) {
        this.entries = List.copyOf(entries);
        filterResults();
    }

    public void close() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        if (previousFocus != null && previousFocus.getScene() == getScene()) {
            previousFocus.requestFocus();
        }
        previousFocus = null;
    }

    public void handleKeyPressed(KeyEvent event) {
        switch (event.getCode()) {
            case ESCAPE -> close();
            case UP -> moveSelection(-1);
            case DOWN -> moveSelection(1);
            case TAB -> moveSelection(event.isShiftDown() ? -1 : 1);
            case ENTER -> run(results.getSelectionModel().getSelectedItem());
            default -> {
                return;
            }
        }
        event.consume();
    }

    private void filterResults() {
        String query = searchKey(search.getText().strip());
        results.getItems().setAll(entries.stream()
                .filter(entry -> searchKey(entry.title() + " " + entry.category()).contains(query))
                .toList());
        results.getSelectionModel().selectFirst();
        results.scrollTo(0);
        int visibleRows = Math.clamp(results.getItems().size(), 1, 6);
        results.setPrefHeight(visibleRows * results.getFixedCellSize() + 4);
    }

    private void moveSelection(int step) {
        int count = results.getItems().size();
        if (count > 0) {
            int next = Math.floorMod(results.getSelectionModel().getSelectedIndex() + step, count);
            results.getSelectionModel().select(next);
            results.scrollTo(next);
        }
    }

    private void run(Entry entry) {
        if (entry != null) {
            close();
            entry.action().run();
        }
    }

    private static String searchKey(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('ı', 'i');
    }
}
