package com.motuslab.ui.experiment;

import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentParameter;
import com.motuslab.model.SimulationRun;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.experiment.ExperimentWorkspace.Mode;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import org.kordamp.ikonli.feather.Feather;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.dateFormat;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.runName;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

class ExperimentDetailPane extends BorderPane {

    public record Actions(
            Runnable onRunSimulation,
            Runnable onSaveParameters,
            Runnable onEditExperiment,
            Runnable onShareExperiment,
            Consumer<Boolean> onToggleArchive,
            Runnable onDeleteExperiment,
            Runnable onOpenComparison,
            Consumer<SimulationRun> onSelectRun,
            Runnable onModeChanged,
            Runnable onToggleInspector,
            Runnable onToggleFocusMode
    ) {
    }

    private static final String RUNNING_MESSAGE = "simulation.running";
    private static final String SAVING_MESSAGE = "parameters.saving";

    private final RunResultPane runResultPane;
    private final RunActionsPane runActions;
    private final PlaybackPane playbackPane;
    private final ComparisonView comparisonView;
    private final Actions actions;

    private final ComboBox<SimulationRun> runSelector = new ComboBox<>();
    private final Label feedbackLabel = new Label();
    private final ProgressIndicator statusProgress = new ProgressIndicator();
    private final HBox feedbackRow = new HBox(8, statusProgress, feedbackLabel);
    private final ToggleButton chartsModeBtn = localized(new ToggleButton("", UiHelper.icon(Feather.TRENDING_UP, 13)), "mode.charts");
    private final ToggleButton playbackModeBtn = localized(new ToggleButton("", UiHelper.icon(Feather.PLAY_CIRCLE, 13)), "mode.playback");
    private final ToggleButton compareModeBtn = localized(new ToggleButton("", UiHelper.icon(Feather.GIT_MERGE, 13)), "mode.compare");
    private final ToggleButton focusModeBtn = localized(new ToggleButton("", UiHelper.icon(Feather.MAXIMIZE_2, 13)), "focus.title");
    private ToggleButton activeMode = chartsModeBtn;

    private final StackPane modeContainer = new StackPane();
    private ScrollPane chartsScroll;

    private SplitPane splitPane;
    private ExperimentParameterEditor parameterEditor;
    private boolean inspectorVisible = true;
    private static final double DEFAULT_INSPECTOR_DIVIDER = 0.74;
    private double lastInspectorDivider = DEFAULT_INSPECTOR_DIVIDER;

    private Button runSimButton;
    private boolean running;
    private boolean savingParameters;
    private boolean updatingRunSelector = false;

    public ExperimentDetailPane(
            RunResultPane runResultPane,
            RunActionsPane runActions,
            PlaybackPane playbackPane,
            ComparisonView comparisonView,
            Actions actions
    ) {
        this.runResultPane = runResultPane;
        this.runActions = runActions;
        this.playbackPane = playbackPane;
        this.comparisonView = comparisonView;
        this.actions = actions;

        feedbackLabel.setMinWidth(0);
        feedbackLabel.setMaxWidth(Double.MAX_VALUE);
        feedbackLabel.getStyleClass().add("ml-text-secondary");
        HBox.setHgrow(feedbackLabel, Priority.ALWAYS);
        Tooltip feedbackTooltip = new Tooltip();
        feedbackTooltip.textProperty().bind(feedbackLabel.textProperty());
        feedbackLabel.setTooltip(feedbackTooltip);
        feedbackRow.setAlignment(Pos.CENTER_LEFT);
        feedbackRow.setMinHeight(22);
        feedbackRow.setPrefHeight(22);
        feedbackRow.setMaxHeight(22);
        statusProgress.setMinSize(16, 16);
        statusProgress.setPrefSize(16, 16);
        statusProgress.setMaxSize(16, 16);
        statusProgress.setVisible(false);
        statusProgress.managedProperty().bind(statusProgress.visibleProperty());
        UiHelper.clearFeedback(feedbackLabel);
        focusModeBtn.getStyleClass().add("ml-mode-btn");
        focusModeBtn.setTooltip(localized(new Tooltip(), "ui.focusModeEscToExit"));
        focusModeBtn.setOnAction(event -> actions.onToggleFocusMode().run());

        configureRunSelector();
        configureModeToggle();
    }

    private void configureRunSelector() {
        bind(runSelector.promptTextProperty(), "ui.selectARun");
        runSelector.setMinWidth(92);
        runSelector.setPrefWidth(184);
        runSelector.setCellFactory(lv -> createRunCell());
        runSelector.setButtonCell(createRunCell());
        runSelector.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingRunSelector) {
                actions.onSelectRun().accept(newVal);
            }
        });
    }

    private void configureModeToggle() {
        // ToggleGroup leaves only the selected button in the Tab order.
        List<ToggleButton> modeButtons = List.of(chartsModeBtn, playbackModeBtn, compareModeBtn);
        chartsModeBtn.setSelected(true);
        for (ToggleButton btn : modeButtons) {
            btn.getStyleClass().add("ml-mode-btn");
            btn.setGraphicTextGap(6);
            btn.setFocusTraversable(true);
            btn.selectedProperty().addListener((obs, oldValue, selected) -> {
                if (selected) {
                    switchMode(btn);
                } else if (activeMode == btn) {
                    btn.setSelected(true);
                }
            });
            btn.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                int step = switch (event.getCode()) {
                    case LEFT, UP -> -1;
                    case RIGHT, DOWN -> 1;
                    default -> 0;
                };
                if (step != 0) {
                    ToggleButton target = modeButtons.get(Math.floorMod(modeButtons.indexOf(btn) + step, modeButtons.size()));
                    target.setSelected(true);
                    target.requestFocus();
                    event.consume();
                }
            });
        }
    }

    private void switchMode(ToggleButton mode) {
        if (activeMode == mode) {
            return;
        }
        ToggleButton previous = activeMode;
        activeMode = mode;
        previous.setSelected(false);
        if (mode == chartsModeBtn) {
            playbackPane.stop();
            modeContainer.getChildren().setAll(chartsScroll);
        } else if (mode == playbackModeBtn) {
            modeContainer.getChildren().setAll(playbackPane);
        } else {
            playbackPane.stop();
            actions.onOpenComparison().run();
            modeContainer.getChildren().setAll(comparisonView);
        }
        actions.onModeChanged().run();
    }

    public Mode getMode() {
        if (activeMode == playbackModeBtn) return Mode.PLAYBACK;
        if (activeMode == compareModeBtn) return Mode.COMPARISON;
        return Mode.CHARTS;
    }

    public void showMode(Mode mode) {
        switch (mode) {
            case CHARTS -> chartsModeBtn.setSelected(true);
            case PLAYBACK -> playbackModeBtn.setSelected(true);
            case COMPARISON -> compareModeBtn.setSelected(true);
        }
    }

    public boolean isChartsMode() {
        return splitPane != null && chartsModeBtn.isSelected();
    }

    public boolean isPlaybackMode() {
        return splitPane != null && playbackModeBtn.isSelected();
    }

    public void setFocusMode(boolean focused) {
        focusModeBtn.setSelected(focused);
    }

    public void renderEmpty() {
        playbackPane.stop();
        running = false;
        savingParameters = false;
        statusProgress.setVisible(false);
        clearFeedback();
        setCenter(null);
        splitPane = null;
        parameterEditor = null;
        runSimButton = null;
    }

    public void showWorkspaceMessage(Supplier<String> message) {
        Label label = new Label();
        bind(label.textProperty(), message);
        label.setWrapText(true);
        label.getStyleClass().add("ml-text-muted");
        StackPane placeholder = new StackPane(label);
        placeholder.getStyleClass().add("ml-island");
        placeholder.setPadding(new Insets(20));
        setCenter(placeholder);
    }

    public void renderExperiment(Experiment experiment, String permission, List<ExperimentParameter> params) {
        clearFeedback();
        runSimButton = null;

        boolean isArchived = experiment.isArchived();
        boolean isOwner = "OWNER".equals(permission);
        boolean canEdit = (isOwner || "EDIT".equals(permission)) && !isArchived;
        boolean canRun = (canEdit || "RUN".equals(permission)) && !isArchived;

        // --- Üst Başlık ve Aksiyon Barı ---
        Label titleLabel = new Label(experiment.getTitle());
        titleLabel.getStyleClass().add("ml-page-title");

        Label simTypeBadge = new Label();
        bind(simTypeBadge.textProperty(), () -> translateCode("simulation", experiment.getSimulationTypeCode(),
                experiment.getSimulationTypeName()));
        simTypeBadge.getStyleClass().add("ml-badge");

        HBox titleRow = new HBox(10, titleLabel, simTypeBadge);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        if (isArchived) {
            Label archiveBadge = localized(new Label(), "ui.archived");
            archiveBadge.getStyleClass().add("ml-badge-warning");
            titleRow.getChildren().add(archiveBadge);
        }

        Label ownerMeta = new Label();
        bind(ownerMeta.textProperty(), () -> "@" + experiment.getOwnerUsername() + " · "
                + translateCode("role", permission, permission));
        ownerMeta.getStyleClass().addAll("ml-text-muted", "ml-mono");

        VBox titleBlock = new VBox(3, titleRow, ownerMeta);
        if (experiment.getDescription() != null && !experiment.getDescription().isBlank()) {
            Label descLabel = new Label(experiment.getDescription());
            descLabel.getStyleClass().add("ml-text-secondary");
            descLabel.setWrapText(true);
            titleBlock.getChildren().add(descLabel);
        }

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        HBox actionBox = new HBox(8);
        actionBox.setAlignment(Pos.CENTER_RIGHT);

        if (canRun) {
            runSimButton = localized(new Button("", UiHelper.icon(Feather.PLAY, 14, "ml-icon-light")), "ui.run");
            runSimButton.getStyleClass().add("ml-btn-primary");
            runSimButton.setGraphicTextGap(6);
            runSimButton.setOnAction(e -> actions.onRunSimulation().run());
            actionBox.getChildren().add(runSimButton);
        }

        MenuButton moreMenu = buildMoreMenu(canEdit, isOwner, isArchived);
        if (moreMenu != null) {
            actionBox.getChildren().add(moreMenu);
        }

        HBox headerBar = new HBox(16, titleBlock, headerSpacer, actionBox);
        headerBar.setAlignment(Pos.TOP_LEFT);

        // --- Mod Seçici + Run Seçici Şeridi ---
        HBox modeBar = new HBox(4, chartsModeBtn, playbackModeBtn, compareModeBtn);
        modeBar.getStyleClass().add("ml-mode-bar");
        modeBar.setAlignment(Pos.CENTER_LEFT);

        Label runLabel = localized(new Label(), "run.label");
        runLabel.getStyleClass().add("ml-text-muted");
        runLabel.setLabelFor(runSelector);
        HBox runGroup = new HBox(8, runLabel, runSelector, runActions);
        runGroup.setAlignment(Pos.CENTER_LEFT);

        FlowPane subToolbar = new FlowPane(10, 8, modeBar, runGroup, focusModeBtn) {
            @Override
            protected double computeMinWidth(double height) {
                return snappedLeftInset() + Math.max(modeBar.prefWidth(-1), runGroup.minWidth(-1)) + snappedRightInset();
            }
        };
        subToolbar.setAlignment(Pos.CENTER_LEFT);
        subToolbar.setRowValignment(VPos.CENTER);
        runGroup.maxWidthProperty().bind(subToolbar.widthProperty());

        VBox topSection = new VBox(10, headerBar, subToolbar, feedbackRow);
        topSection.setPadding(new Insets(16, 20, 10, 20));

        // --- Grafikler İçeriği ---
        VBox chartsWrap = new VBox(runResultPane);
        chartsWrap.setPadding(new Insets(6, 20, 20, 20));

        chartsScroll = new ScrollPane(chartsWrap);
        chartsScroll.setFitToWidth(true);
        chartsScroll.getStyleClass().add("ml-scroll-pane");

        chartsModeBtn.setSelected(true);
        modeContainer.getChildren().setAll(chartsScroll);
        VBox.setVgrow(modeContainer, Priority.ALWAYS);

        VBox mainArea = new VBox(topSection, modeContainer);
        mainArea.getStyleClass().add("ml-island");

        // --- Sağ Inspector (Sadece Parametreler) ---
        parameterEditor = new ExperimentParameterEditor(params, canEdit,
                actions.onToggleInspector(), actions.onSaveParameters(), this::updateRunAction);
        parameterEditor.setSaving(savingParameters);
        parameterEditor.markParametersSaved(parameterEditor.getParameterTexts());

        splitPane = new SplitPane();
        splitPane.getStyleClass().add("ml-workbench-split");
        SplitPane.setResizableWithParent(parameterEditor, false);

        if (inspectorVisible) {
            splitPane.getItems().setAll(mainArea, parameterEditor);
            splitPane.setDividerPositions(lastInspectorDivider);
        } else {
            splitPane.getItems().setAll(mainArea);
        }

        setCenter(splitPane);
    }

    public boolean toggleInspector() {
        if (splitPane == null || parameterEditor == null) {
            inspectorVisible = !inspectorVisible;
            return inspectorVisible;
        }
        if (inspectorVisible) {
            double[] pos = splitPane.getDividerPositions();
            if (pos.length > 0) {
                lastInspectorDivider = pos[0];
            }
            splitPane.getItems().remove(parameterEditor);
            inspectorVisible = false;
        } else {
            splitPane.getItems().add(parameterEditor);
            splitPane.setDividerPositions(lastInspectorDivider);
            inspectorVisible = true;
        }
        return inspectorVisible;
    }

    public boolean isInspectorVisible() {
        return inspectorVisible;
    }

    public void setInspectorVisible(boolean visible) {
        if (inspectorVisible != visible) {
            toggleInspector();
        }
    }

    public void resetInspectorDivider() {
        lastInspectorDivider = DEFAULT_INSPECTOR_DIVIDER;
        if (splitPane != null && inspectorVisible) {
            splitPane.setDividerPositions(lastInspectorDivider);
        }
    }

    private MenuButton buildMoreMenu(boolean canEdit, boolean isOwner, boolean isArchived) {
        MenuButton menu = new MenuButton("", UiHelper.icon(Feather.MORE_VERTICAL, 16));
        menu.getStyleClass().add("ml-btn-secondary");

        if (canEdit) {
            MenuItem editItem = localized(new MenuItem("", UiHelper.icon(Feather.EDIT_2, 14)), "ui.editExperiment");
            editItem.setOnAction(e -> actions.onEditExperiment().run());
            menu.getItems().add(editItem);
        }
        if (isOwner) {
            if (!isArchived) {
                MenuItem shareItem = localized(new MenuItem("", UiHelper.icon(Feather.SHARE_2, 14)), "ui.share");
                shareItem.setOnAction(e -> actions.onShareExperiment().run());
                menu.getItems().add(shareItem);
            }
            MenuItem archiveItem = localized(new MenuItem("", UiHelper.icon(Feather.ARCHIVE, 14)),
                    isArchived ? "ui.restoreFromArchive" : "ui.archiveExperiment");
            archiveItem.setOnAction(e -> actions.onToggleArchive().accept(!isArchived));
            menu.getItems().add(archiveItem);

            menu.getItems().add(new SeparatorMenuItem());

            MenuItem deleteItem = localized(new MenuItem("", UiHelper.icon(Feather.TRASH_2, 14, "ml-icon-danger")), "ui.deleteExperiment");
            deleteItem.setOnAction(e -> actions.onDeleteExperiment().run());
            menu.getItems().add(deleteItem);
        }

        return menu.getItems().isEmpty() ? null : menu;
    }

    public void setRuns(List<SimulationRun> runs, Integer selectRunId) {
        updatingRunSelector = true;
        runSelector.setItems(FXCollections.observableArrayList(runs));

        SimulationRun target = null;
        if (selectRunId != null) {
            target = runs.stream().filter(r -> r.getId() == selectRunId).findFirst().orElse(null);
        }
        if (target == null && !runs.isEmpty()) {
            target = runs.getFirst();
        }

        if (target != null) {
            runSelector.getSelectionModel().select(target);
        } else {
            runSelector.getSelectionModel().clearSelection();
            runSelector.setValue(null);
        }
        runSelector.setDisable(runs.isEmpty());
        updatingRunSelector = false;
        actions.onSelectRun().accept(target);
    }

    void markParametersSaved(Map<Integer, String> submittedTexts) {
        if (parameterEditor != null) {
            parameterEditor.markParametersSaved(submittedTexts);
        }
    }

    Map<Integer, String> getParameterTexts() {
        return parameterEditor == null ? Map.of() : parameterEditor.getParameterTexts();
    }

    Map<Integer, String> getParameterDraft() {
        return parameterEditor == null ? Map.of() : parameterEditor.getParameterDraft();
    }

    void restoreParameterDraft(Map<Integer, String> draft) {
        if (parameterEditor != null) {
            parameterEditor.restoreParameterDraft(draft);
        }
    }

    Map<Integer, Double> readParameterValues() {
        return parameterEditor == null ? Map.of() : parameterEditor.readParameterValues();
    }

    boolean validateParametersForSubmission() {
        if (parameterEditor == null || parameterEditor.isValid()) {
            return true;
        }
        if (!inspectorVisible) {
            actions.onToggleInspector().run();
        }
        parameterEditor.focusFirstInvalidField();
        return false;
    }

    private void updateRunAction() {
        if (runSimButton != null) {
            runSimButton.setDisable(running || savingParameters || (parameterEditor != null && !parameterEditor.isValid()));
        }
    }

    public void setRunningState(boolean running) {
        boolean stateChanged = this.running != running;
        this.running = running;
        if (stateChanged && (running || isProgressMessage())) {
            clearFeedback();
        }
        statusProgress.setVisible(running || savingParameters);
        updateRunAction();
    }

    public void setSavingParameters(boolean saving) {
        boolean stateChanged = savingParameters != saving;
        savingParameters = saving;
        if (parameterEditor != null) {
            parameterEditor.setSaving(saving);
        }
        if (stateChanged && (saving || isProgressMessage())) {
            clearFeedback();
        }
        statusProgress.setVisible(running || savingParameters);
        updateRunAction();
    }

    public void showFeedback(Supplier<String> message, boolean isError) {
        UiHelper.setFeedback(feedbackLabel, message, isError);
    }

    public void clearFeedback() {
        if (running || savingParameters) {
            feedbackLabel.getStyleClass().removeAll("ml-feedback-error", "ml-feedback-success");
            bind(feedbackLabel.textProperty(), savingParameters ? SAVING_MESSAGE : RUNNING_MESSAGE);
            feedbackLabel.setManaged(true);
            feedbackLabel.setVisible(true);
        } else {
            UiHelper.clearFeedback(feedbackLabel);
        }
    }

    private boolean isProgressMessage() {
        return tr(RUNNING_MESSAGE).equals(feedbackLabel.getText()) || tr(SAVING_MESSAGE).equals(feedbackLabel.getText());
    }

    private static ListCell<SimulationRun> createRunCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(SimulationRun item, boolean empty) {
                super.updateItem(item, empty);
                textProperty().unbind();
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    bind(textProperty(), () -> {
                        String time = item.getCreatedAt() != null ? item.getCreatedAt().format(dateFormat("date.time")) : "-";
                        return runName(item) + " · " + translateCode("status", item.getStatus(), item.getStatus())
                                + " (" + time + ")";
                    });
                    String user = item.getTriggeredByUsername();
                    Tooltip tooltip = new Tooltip();
                    tooltip.textProperty().bind(textProperty().concat(user == null || user.isBlank() ? "" : " · @" + user));
                    setTooltip(tooltip);
                }
            }
        };
    }

}
