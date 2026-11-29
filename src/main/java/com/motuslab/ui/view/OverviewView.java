package com.motuslab.ui.view;

import com.motuslab.model.Experiment;
import com.motuslab.ui.UiHelper;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public class OverviewView extends ScrollPane {

    private static final DateTimeFormatter SHORT_DATE_FMT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.of("tr", "TR"));

    private final Consumer<Experiment> onOpenExperiment;
    private final VBox content = new VBox(16);
    private final VBox recentList = new VBox();
    private final VBox resumeSection = new VBox(8);
    private final HBox header = new HBox(12);
    private final FlowPane actions = new FlowPane(8, 8);
    private final Button compareButton = new Button("Karşılaştırma");
    private final VBox firstExperiment;
    private Experiment comparisonExperiment;

    public OverviewView(
            Runnable onNewExperiment,
            Consumer<Experiment> onOpenComparison,
            Consumer<Experiment> onOpenExperiment
    ) {
        this.onOpenExperiment = onOpenExperiment;
        setFitToWidth(true);
        getStyleClass().add("ml-scroll-pane");

        Label title = new Label("Çalışma Alanı");
        title.getStyleClass().add("ml-page-title");
        compareButton.getStyleClass().add("ml-btn-secondary");
        compareButton.setOnAction(event -> onOpenComparison.accept(comparisonExperiment));
        actions.setAlignment(Pos.CENTER_RIGHT);
        actions.getChildren().add(newExperimentButton(onNewExperiment));
        HBox.setHgrow(actions, Priority.ALWAYS);
        header.getChildren().setAll(title, actions);
        header.setAlignment(Pos.CENTER_LEFT);

        recentList.getStyleClass().add("ml-editorial-list");
        resumeSection.managedProperty().bind(resumeSection.visibleProperty());
        resumeSection.setVisible(false);
        content.getStyleClass().add("ml-detail-pane");
        setContent(content);

        Label firstTitle = new Label("İlk deneyini oluştur");
        firstTitle.getStyleClass().add("ml-page-title");
        Label firstHint = new Label("Bir simülasyon türü seçerek başlayabilirsin.");
        firstHint.getStyleClass().add("ml-text-secondary");
        firstExperiment = new VBox(10, firstTitle, firstHint, newExperimentButton(onNewExperiment));
        firstExperiment.setAlignment(Pos.CENTER_LEFT);
        firstExperiment.getStyleClass().add("ml-card");

        showCatalogMessage("Deneyler yükleniyor…");
    }

    public void showCatalogMessage(String message) {
        Label label = new Label(message);
        label.getStyleClass().add("ml-text-secondary");
        content.getChildren().setAll(label);
    }

    public void setExperiments(List<Experiment> experiments) {
        if (experiments.isEmpty()) {
            content.getChildren().setAll(firstExperiment);
            return;
        }

        comparisonExperiment = experiments.stream().filter(e -> e.getCompletedRunCount() >= 2)
                .findFirst().orElse(null);
        actions.getChildren().remove(compareButton);
        if (comparisonExperiment != null) {
            actions.getChildren().addFirst(compareButton);
        }

        Integer focusedId = getScene() != null && getScene().getFocusOwner() instanceof Button button
                && button.getParent() == recentList ? (Integer) button.getUserData() : null;
        List<Button> rows = experiments.stream().limit(7)
                .map(exp -> buildExperimentRow(exp, exp.getSimulationTypeName(), () -> onOpenExperiment.accept(exp)))
                .toList();
        recentList.getChildren().setAll(rows);
        Label recentTitle = new Label("Son Deneyler");
        recentTitle.getStyleClass().add("ml-section-title");
        content.getChildren().setAll(header, resumeSection, recentTitle, recentList);
        if (focusedId != null) {
            rows.stream().filter(row -> focusedId.equals(row.getUserData())).findFirst().ifPresent(Button::requestFocus);
        }
    }

    public void setRecentWorkspace(Experiment experiment, String mode, Runnable resume) {
        resumeSection.setVisible(experiment != null);
        if (experiment == null) {
            resumeSection.getChildren().clear();
            return;
        }
        Label heading = new Label("Son Açılan");
        heading.getStyleClass().add("ml-section-title");
        Button row = buildExperimentRow(experiment, mode, resume);
        VBox card = new VBox(row);
        card.getStyleClass().add("ml-editorial-list");
        resumeSection.getChildren().setAll(heading, card);
    }

    private Button newExperimentButton(Runnable onNewExperiment) {
        Button button = new Button("Yeni Deney", UiHelper.icon(Feather.PLUS, 15, "ml-icon-light"));
        button.getStyleClass().add("ml-btn-primary");
        button.setOnAction(event -> onNewExperiment.run());
        return button;
    }

    private Button buildExperimentRow(Experiment experiment, String subtitle, Runnable open) {
        Label title = new Label(experiment.getTitle());
        title.getStyleClass().add("ml-text-bold");
        Label type = new Label(subtitle);
        type.getStyleClass().add("ml-text-secondary");
        VBox description = new VBox(3, title, type);
        description.setMinWidth(0);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label date = new Label(experiment.getUpdatedAt() == null ? "" : experiment.getUpdatedAt().format(SHORT_DATE_FMT));
        date.getStyleClass().addAll("ml-mono", "ml-text-secondary");
        HBox details = new HBox(10, description, spacer, date);
        if (experiment.isArchived()) {
            Label archive = new Label("Arşiv");
            archive.getStyleClass().add("ml-text-secondary");
            details.getChildren().add(archive);
        }
        details.getChildren().add(UiHelper.icon(Feather.ARROW_RIGHT, 14));
        details.setAlignment(Pos.CENTER_LEFT);
        details.setMaxWidth(Double.MAX_VALUE);

        Button row = new Button(experiment.getTitle(), details);
        row.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        row.setUserData(experiment.getId());
        row.setAccessibleText(experiment.getTitle() + ", " + subtitle
                + (experiment.isArchived() ? ", Arşiv" : ""));
        row.setMaxWidth(Double.MAX_VALUE);
        row.setMinWidth(0);
        row.getStyleClass().add("ml-editorial-row");
        details.prefWidthProperty().bind(Bindings.createDoubleBinding(
                () -> Math.max(0, row.getWidth() - row.getInsets().getLeft() - row.getInsets().getRight()),
                row.widthProperty(), row.insetsProperty()));
        row.setOnAction(event -> open.run());
        return row;
    }
}
