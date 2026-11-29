package com.motuslab.ui.workbench;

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

import java.util.List;
import java.util.function.Consumer;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.dateFormat;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

class OverviewView extends ScrollPane {

    private final Consumer<Experiment> onOpenExperiment;
    private final VBox content = new VBox(16);
    private final VBox recentList = new VBox();
    private final VBox resumeSection = new VBox(8);
    private final HBox header = new HBox(12);
    private final FlowPane actions = new FlowPane(8, 8);
    private final Button compareButton = localized(new Button(), "comparison.title");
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

        Label title = localized(new Label(), "workspace.title");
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

        Label firstTitle = localized(new Label(), "ui.createYourFirstExperiment");
        firstTitle.getStyleClass().add("ml-page-title");
        Label firstHint = localized(new Label(), "ui.chooseASimulationTypeToGetStarted");
        firstHint.getStyleClass().add("ml-text-secondary");
        firstExperiment = new VBox(10, firstTitle, firstHint, newExperimentButton(onNewExperiment));
        firstExperiment.setAlignment(Pos.CENTER_LEFT);
        firstExperiment.getStyleClass().add("ml-card");

        showCatalogMessage("overview.loading");
    }

    public void showCatalogMessage(String message) {
        Label label = localized(new Label(), message);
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
                .map(exp -> buildExperimentRow(exp, () -> translateCode("simulation", exp.getSimulationTypeCode(),
                        exp.getSimulationTypeName()), () -> onOpenExperiment.accept(exp)))
                .toList();
        recentList.getChildren().setAll(rows);
        Label recentTitle = localized(new Label(), "ui.recentExperiments");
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
        Label heading = localized(new Label(), "overview.lastOpened");
        heading.getStyleClass().add("ml-section-title");
        Button row = buildExperimentRow(experiment, message(mode), resume);
        VBox card = new VBox(row);
        card.getStyleClass().add("ml-editorial-list");
        resumeSection.getChildren().setAll(heading, card);
    }

    private Button newExperimentButton(Runnable onNewExperiment) {
        Button button = localized(new Button("", UiHelper.icon(Feather.PLUS, 15, "ml-icon-light")), "ui.newExperiment");
        button.getStyleClass().add("ml-btn-primary");
        button.setOnAction(event -> onNewExperiment.run());
        return button;
    }

    private Button buildExperimentRow(Experiment experiment, java.util.function.Supplier<String> subtitle, Runnable open) {
        Label title = new Label(experiment.getTitle());
        title.getStyleClass().add("ml-text-bold");
        Label type = new Label();
        bind(type.textProperty(), subtitle);
        type.getStyleClass().add("ml-text-secondary");
        VBox description = new VBox(3, title, type);
        description.setMinWidth(0);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label date = new Label();
        bind(date.textProperty(), () -> experiment.getUpdatedAt() == null ? ""
                : experiment.getUpdatedAt().format(dateFormat("date.short")));
        date.getStyleClass().addAll("ml-mono", "ml-text-secondary");
        HBox details = new HBox(10, description, spacer, date);
        if (experiment.isArchived()) {
            Label archive = localized(new Label(), "experiment.archive");
            archive.getStyleClass().add("ml-text-secondary");
            details.getChildren().add(archive);
        }
        details.getChildren().add(UiHelper.icon(Feather.ARROW_RIGHT, 14));
        details.setAlignment(Pos.CENTER_LEFT);
        details.setMaxWidth(Double.MAX_VALUE);

        Button row = new Button(experiment.getTitle(), details);
        row.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        row.setUserData(experiment.getId());
        bind(row.accessibleTextProperty(), () -> experiment.getTitle() + ", " + subtitle.get()
                + (experiment.isArchived() ? tr("experiment.archivedSuffix") : ""));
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
