package com.motuslab.ui.component;

import com.motuslab.model.Experiment;
import com.motuslab.model.User;
import com.motuslab.ui.UiHelper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.observe;
import static com.motuslab.ui.I18n.translateCode;
import static com.motuslab.ui.I18n.locale;

public class ExplorerPane extends VBox {

    public record Actions(
            Runnable onNewExperiment,
            Runnable onRefresh,
            Consumer<Experiment> onOpenExperiment,
            Consumer<Experiment> onEditExperiment,
            Consumer<Experiment> onShareExperiment,
            BiConsumer<Experiment, Boolean> onToggleArchive,
            Consumer<Experiment> onDeleteExperiment
    ) {
    }

    private sealed interface TreeNode permits CategoryNode, ExperimentNode {
    }

    private record CategoryNode(String title, int count, Feather icon) implements TreeNode {
    }

    private record ExperimentNode(Experiment experiment) implements TreeNode {
    }

    private final User currentUser;
    private final Actions actions;

    private final TextField searchField = new TextField();
    private final TreeView<TreeNode> treeView = new TreeView<>();
    private final VBox emptySearch = new VBox(6);
    private final Map<String, Boolean> expandedCategories = new HashMap<>();

    private List<Experiment> allExperiments = List.of();
    private Integer preferredExperimentId;
    private String preferredCategoryTitle;
    private boolean rebuildingTree;

    public ExplorerPane(User currentUser, Actions actions) {
        super(8);
        this.currentUser = currentUser;
        this.actions = actions;
        observe(this, () -> {
            if (getScene() != null && !searchField.getText().isBlank()) {
                rebuildTree();
            }
        });

        getStyleClass().addAll("ml-island", "ml-explorer-pane");
        setMinWidth(190);
        setPrefWidth(240);
        setMaxWidth(380);

        // --- Üst Başlık ve Hızlı Butonlar ---
        Label kicker = localized(new Label(), "explorer.title");
        kicker.getStyleClass().add("ml-inspector-kicker");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button newBtn = new Button("", UiHelper.icon(Feather.PLUS, 14));
        newBtn.getStyleClass().add("ml-icon-btn");
        newBtn.setFocusTraversable(false);
        newBtn.setTooltip(localized(new Tooltip(), "ui.newExperiment"));
        newBtn.setOnAction(e -> actions.onNewExperiment().run());

        Button refreshBtn = new Button("", UiHelper.icon(Feather.REFRESH_CW, 13));
        refreshBtn.getStyleClass().add("ml-icon-btn");
        refreshBtn.setFocusTraversable(false);
        refreshBtn.setTooltip(localized(new Tooltip(), "ui.refresh"));
        refreshBtn.setOnAction(e -> actions.onRefresh().run());

        HBox header = new HBox(4, kicker, spacer, newBtn, refreshBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("ml-panel-header");

        // --- Arama Kutusu ---
        bind(searchField.promptTextProperty(), "ui.searchExperiments");
        searchField.getStyleClass().add("ml-explorer-search");
        searchField.textProperty().addListener((obs, o, n) -> rebuildTree());

        // --- Deney Ağacı ---
        treeView.setShowRoot(false);
        treeView.getStyleClass().add("ml-explorer-tree");
        treeView.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, item) -> {
            if (rebuildingTree || item == null) {
                return;
            }
            if (item.getValue() instanceof ExperimentNode node) {
                preferredExperimentId = node.experiment().getId();
                preferredCategoryTitle = null;
            } else if (item.getValue() instanceof CategoryNode category) {
                preferredExperimentId = null;
                preferredCategoryTitle = category.title();
            }
        });

        treeView.setCellFactory(tv -> new TreeCell<>() {
            @Override
            protected void updateItem(TreeNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setContextMenu(null);
                    return;
                }

                if (item instanceof CategoryNode cat) {
                    Label lbl = localized(new Label(), cat.title());
                    lbl.getStyleClass().add("ml-tree-category");

                    Region sp = new Region();
                    HBox.setHgrow(sp, Priority.ALWAYS);

                    Label count = new Label(String.valueOf(cat.count()));
                    count.getStyleClass().addAll("ml-mono", "ml-text-muted");

                    HBox row = new HBox(6, UiHelper.icon(cat.icon(), 13), lbl, sp, count);
                    row.setAlignment(Pos.CENTER_LEFT);
                    setText(null);
                    setGraphic(row);
                    setContextMenu(null);
                } else if (item instanceof ExperimentNode expNode) {
                    Experiment exp = expNode.experiment();

                    Label title = new Label(exp.getTitle());
                    title.getStyleClass().add("ml-tree-exp-title");

                    Region sp = new Region();
                    HBox.setHgrow(sp, Priority.ALWAYS);

                    String runText = exp.getLastRunNumber() > 0 ? "#" + exp.getLastRunNumber() : "";
                    Label runLbl = new Label(runText);
                    runLbl.getStyleClass().addAll("ml-mono", "ml-text-muted");

                    HBox row = new HBox(6, UiHelper.icon(Feather.SLIDERS, 12), title, sp, runLbl);
                    row.setAlignment(Pos.CENTER_LEFT);
                    setText(null);
                    setGraphic(row);
                    setContextMenu(buildContextMenu(exp));
                }
            }
        });

        treeView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 1 && e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                openSelectedExperiment();
            }
        });
        treeView.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && openSelectedExperiment()) {
                e.consume();
            }
        });

        Label noResults = localized(new Label(), "ui.noExperimentsMatchYourSearch");
        noResults.getStyleClass().add("ml-text-muted");
        noResults.setWrapText(true);
        Hyperlink clearSearch = localized(new Hyperlink(), "ui.clearSearch");
        clearSearch.setOnAction(event -> {
            searchField.clear();
            searchField.requestFocus();
        });
        emptySearch.setAlignment(Pos.CENTER);
        emptySearch.getChildren().setAll(noResults, clearSearch);
        emptySearch.setVisible(false);
        emptySearch.managedProperty().bind(emptySearch.visibleProperty());
        treeView.managedProperty().bind(treeView.visibleProperty());
        StackPane treeArea = new StackPane(treeView, emptySearch);
        VBox.setVgrow(treeArea, Priority.ALWAYS);
        getChildren().addAll(header, searchField, treeArea);
    }

    private boolean openSelectedExperiment() {
        TreeItem<TreeNode> selected = treeView.getSelectionModel().getSelectedItem();
        if (selected == null || !(selected.getValue() instanceof ExperimentNode node)) {
            return false;
        }
        actions.onOpenExperiment().accept(node.experiment());
        return true;
    }

    public void selectActiveExperiment(Integer experimentId) {
        preferredExperimentId = experimentId;
        preferredCategoryTitle = null;
        restoreSelection(true);
    }

    public void setExperiments(List<Experiment> experiments) {
        this.allExperiments = experiments != null ? experiments : List.of();
        rebuildTree();
    }

    private void rebuildTree() {
        String query = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(locale());

        List<Experiment> filtered = allExperiments.stream()
                .filter(exp -> {
                    if (query.isEmpty()) return true;
                    String t = exp.getTitle() != null ? exp.getTitle().toLowerCase(locale()) : "";
                    String type = translateCode("simulation", exp.getSimulationTypeCode(), exp.getSimulationTypeName());
                    String s = type == null ? "" : type.toLowerCase(locale());
                    String o = exp.getOwnerUsername() != null ? exp.getOwnerUsername().toLowerCase(locale()) : "";
                    return t.contains(query) || s.contains(query) || o.contains(query);
                })
                .toList();

        List<Experiment> myActive = filtered.stream()
                .filter(e -> !e.isArchived() && e.getOwnerId() == currentUser.getId())
                .toList();

        List<Experiment> shared = filtered.stream()
                .filter(e -> !e.isArchived() && e.getOwnerId() != currentUser.getId())
                .toList();

        List<Experiment> archived = filtered.stream()
                .filter(Experiment::isArchived)
                .toList();

        TreeItem<TreeNode> root = new TreeItem<>();
        root.getChildren().add(buildCategory("ui.activeExperiments", Feather.LAYERS, myActive, true));
        root.getChildren().add(buildCategory("ui.shared", Feather.USERS, shared, !shared.isEmpty()));
        root.getChildren().add(buildCategory("experiment.archive", Feather.ARCHIVE, archived, false));

        rebuildingTree = true;
        treeView.setRoot(root);
        restoreSelection(false);
        rebuildingTree = false;
        boolean noMatches = !query.isEmpty() && filtered.isEmpty();
        treeView.setVisible(!noMatches);
        emptySearch.setVisible(noMatches);
    }

    private void restoreSelection(boolean expandCategory) {
        TreeItem<TreeNode> root = treeView.getRoot();
        if (root != null && (preferredExperimentId != null || preferredCategoryTitle != null)) {
            for (TreeItem<TreeNode> category : root.getChildren()) {
                if (category.getValue() instanceof CategoryNode node && node.title().equals(preferredCategoryTitle)) {
                    treeView.getSelectionModel().select(category);
                    return;
                }
                for (TreeItem<TreeNode> item : category.getChildren()) {
                    if (item.getValue() instanceof ExperimentNode node
                            && preferredExperimentId != null && node.experiment().getId() == preferredExperimentId) {
                        if (expandCategory) {
                            category.setExpanded(true);
                        }
                        if (category.isExpanded()) {
                            treeView.getSelectionModel().select(item);
                            if (expandCategory) {
                                treeView.scrollTo(treeView.getRow(item));
                            }
                        } else {
                            treeView.getSelectionModel().clearSelection();
                        }
                        return;
                    }
                }
            }
        }
        treeView.getSelectionModel().clearSelection();
    }

    private TreeItem<TreeNode> buildCategory(String title, Feather icon, List<Experiment> items, boolean expanded) {
        TreeItem<TreeNode> catItem = new TreeItem<>(new CategoryNode(title, items.size(), icon));
        catItem.setExpanded(expandedCategories.computeIfAbsent(title, key -> expanded));
        catItem.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> expandedCategories.put(title, isExpanded));
        for (Experiment exp : items) {
            catItem.getChildren().add(new TreeItem<>(new ExperimentNode(exp)));
        }
        return catItem;
    }

    private ContextMenu buildContextMenu(Experiment exp) {
        ContextMenu menu = new ContextMenu();
        boolean isOwnerOrAdmin = exp.getOwnerId() == currentUser.getId() || currentUser.isAdmin();

        MenuItem openItem = localized(new MenuItem("", UiHelper.icon(Feather.EXTERNAL_LINK, 13)), "ui.open");
        openItem.setOnAction(e -> actions.onOpenExperiment().accept(exp));
        menu.getItems().add(openItem);

        if (isOwnerOrAdmin) {
            if (!exp.isArchived()) {
                MenuItem editItem = localized(new MenuItem("", UiHelper.icon(Feather.EDIT_2, 13)), "ui.edit");
                editItem.setOnAction(e -> actions.onEditExperiment().accept(exp));

                MenuItem shareItem = localized(new MenuItem("", UiHelper.icon(Feather.SHARE_2, 13)), "ui.share");
                shareItem.setOnAction(e -> actions.onShareExperiment().accept(exp));

                menu.getItems().addAll(editItem, shareItem);
            }

            MenuItem archiveItem = localized(new MenuItem("", UiHelper.icon(Feather.ARCHIVE, 13)),
                    exp.isArchived() ? "ui.restoreFromArchive" : "ui.archiveExperiment");
            archiveItem.setOnAction(e -> actions.onToggleArchive().accept(exp, !exp.isArchived()));

            MenuItem deleteItem = localized(new MenuItem("", UiHelper.icon(Feather.TRASH_2, 13, "ml-icon-danger")), "ui.delete");
            deleteItem.setOnAction(e -> actions.onDeleteExperiment().accept(exp));

            menu.getItems().addAll(archiveItem, new SeparatorMenuItem(), deleteItem);
        }

        return menu;
    }
}
