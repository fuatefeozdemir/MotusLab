package com.motuslab.ui.dialog;

import com.motuslab.model.Experiment;
import com.motuslab.model.SimulationType;
import com.motuslab.service.ExperimentService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.Optional;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.cells;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

public final class NewExperimentDialog {

    private NewExperimentDialog() {
    }

    public static Optional<Experiment> show(ExperimentService experimentService) {
        Dialog<Experiment> dialog = new Dialog<>();
        bind(dialog.titleProperty(), "ui.createExperiment");
        bind(dialog.headerTextProperty(), "ui.enterTheExperimentDetails");
        UiHelper.styleDialog(dialog);

        ButtonType createBtnType = new ButtonType(tr("ui.create"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(createBtnType, ButtonType.CANCEL);

        TextField titleField = new TextField();
        bind(titleField.promptTextProperty(), "ui.eg45degreeProjectileMotion");

        ComboBox<SimulationType> simTypeBox = new ComboBox<>();
        simTypeBox.setMaxWidth(Double.MAX_VALUE);
        cells(simTypeBox, type -> translateCode("simulation", type.getCode(), type.getName()));
        bind(simTypeBox.promptTextProperty(), "ui.loadingSimulationTypes");

        TextArea descArea = new TextArea();
        bind(descArea.promptTextProperty(), "ui.descriptionOptional");
        descArea.setPrefRowCount(3);
        descArea.setWrapText(true);

        VBox content = new VBox(10,
                localized(new Label(), "ui.title"), titleField,
                localized(new Label(), "simulation.type"), simTypeBox,
                localized(new Label(), "ui.description"), descArea
        );
        content.setPrefWidth(360);
        dialog.getDialogPane().setContent(content);

        Button createBtn = (Button) dialog.getDialogPane().lookupButton(createBtnType);
        bind(createBtn.textProperty(), "ui.create");
        createBtn.disableProperty().bind(simTypeBox.valueProperty().isNull());
        createBtn.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            SimulationType selectedType = simTypeBox.getValue();
            if (selectedType == null) {
                return;
            }
            String title = titleField.getText();
            String description = descArea.getText();
            UiHelper.submitDialog(dialog, () ->
                    experimentService.createExperiment(selectedType.getId(), title, description, null),
                    "ui.couldNotCreateTheExperiment");
        });

        dialog.setResultConverter(button -> null);
        dialog.setOnShown(event -> UiTasks.run(experimentService::getAllSimulationTypes, types -> {
            if (dialog.isShowing()) {
                simTypeBox.setItems(FXCollections.observableArrayList(types));
                bind(simTypeBox.promptTextProperty(), "ui.selectASimulationType");
                simTypeBox.getSelectionModel().selectFirst();
            }
        }, error -> {
            if (dialog.isShowing()) {
                UiHelper.showError("ui.couldNotLoadSimulationTypes", () -> UiTasks.errorMessage(error));
                dialog.close();
            }
        }));

        return dialog.showAndWait();
    }
}
