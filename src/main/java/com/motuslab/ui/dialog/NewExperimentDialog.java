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

public final class NewExperimentDialog {

    private NewExperimentDialog() {
    }

    public static Optional<Experiment> show(ExperimentService experimentService) {
        Dialog<Experiment> dialog = new Dialog<>();
        dialog.setTitle("Yeni Deney Oluştur");
        dialog.setHeaderText("Deney bilgilerini girin");
        UiHelper.styleDialog(dialog);

        ButtonType createBtnType = new ButtonType("Oluştur", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(createBtnType, ButtonType.CANCEL);

        TextField titleField = new TextField();
        titleField.setPromptText("Örn: 45 Derece Eğik Atış");

        ComboBox<SimulationType> simTypeBox = new ComboBox<>();
        simTypeBox.setMaxWidth(Double.MAX_VALUE);
        simTypeBox.setPromptText("Simülasyon türleri yükleniyor...");

        TextArea descArea = new TextArea();
        descArea.setPromptText("Açıklama (opsiyonel)");
        descArea.setPrefRowCount(3);
        descArea.setWrapText(true);

        VBox content = new VBox(10,
                new Label("Başlık"), titleField,
                new Label("Simülasyon Türü"), simTypeBox,
                new Label("Açıklama"), descArea
        );
        content.setPrefWidth(360);
        dialog.getDialogPane().setContent(content);

        Button createBtn = (Button) dialog.getDialogPane().lookupButton(createBtnType);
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
                    "Deney oluşturulamadı");
        });

        dialog.setResultConverter(button -> null);
        dialog.setOnShown(event -> UiTasks.run(experimentService::getAllSimulationTypes, types -> {
            if (dialog.isShowing()) {
                simTypeBox.setItems(FXCollections.observableArrayList(types));
                simTypeBox.setPromptText("Simülasyon türü seçin");
                simTypeBox.getSelectionModel().selectFirst();
            }
        }, error -> {
            if (dialog.isShowing()) {
                UiHelper.showError("Simülasyon türleri alınamadı", UiTasks.errorMessage(error));
                dialog.close();
            }
        }));

        return dialog.showAndWait();
    }
}
