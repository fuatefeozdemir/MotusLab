package com.motuslab.ui.dialog;

import com.motuslab.model.Experiment;
import com.motuslab.service.ExperimentService;
import com.motuslab.ui.UiHelper;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.tr;

public final class EditExperimentDialog {

    private EditExperimentDialog() {
    }

    public static boolean show(Experiment experiment, ExperimentService experimentService) {
        Dialog<Boolean> dialog = new Dialog<>();
        bind(dialog.titleProperty(), "ui.editExperiment");
        bind(dialog.headerTextProperty(), "ui.updateTheExperimentTitleAndDescription");
        UiHelper.styleDialog(dialog);

        ButtonType saveBtnType = new ButtonType(tr("ui.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtnType, ButtonType.CANCEL);

        TextField titleField = new TextField(experiment.getTitle() != null ? experiment.getTitle() : "");
        bind(titleField.promptTextProperty(), "ui.experimentTitle");

        TextArea descArea = new TextArea(experiment.getDescription() != null ? experiment.getDescription() : "");
        bind(descArea.promptTextProperty(), "ui.descriptionOptional");
        descArea.setPrefRowCount(4);
        descArea.setWrapText(true);

        VBox content = new VBox(10,
                localized(new Label(), "ui.title"), titleField,
                localized(new Label(), "ui.description"), descArea
        );
        content.setPrefWidth(400);
        dialog.getDialogPane().setContent(content);

        Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveBtnType);
        bind(saveBtn.textProperty(), "ui.save");
        saveBtn.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            String title = titleField.getText();
            String description = descArea.getText();
            UiHelper.submitDialog(dialog, () -> {
                experimentService.updateExperimentDetails(experiment.getId(), title, description);
                return true;
            }, "ui.couldNotUpdateTheExperiment");
        });

        dialog.setResultConverter(button -> null);

        return dialog.showAndWait().orElse(false);
    }
}
