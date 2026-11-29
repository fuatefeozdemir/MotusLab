package com.motuslab.ui.dialog;

import com.motuslab.model.SimulationRun;
import com.motuslab.service.SimulationRunService;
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

public final class EditRunDialog {

    private EditRunDialog() {
    }

    public static boolean show(SimulationRun run, SimulationRunService simulationRunService) {
        Dialog<Boolean> dialog = new Dialog<>();
        bind(dialog.titleProperty(), "ui.editRun");
        bind(dialog.headerTextProperty(), () -> tr("run.editHeader", tr("run.number", run.getRunNumber())));
        UiHelper.styleDialog(dialog);

        ButtonType saveBtnType = new ButtonType(tr("ui.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtnType, ButtonType.CANCEL);

        TextField nameField = new TextField(run.getName() != null ? run.getName() : "");
        bind(nameField.promptTextProperty(), "ui.optionalNameEgHighspeedTest");

        TextArea notesArea = new TextArea(run.getNotes() != null ? run.getNotes() : "");
        bind(notesArea.promptTextProperty(), "ui.observationsOrNotesAboutThisRun");
        notesArea.setPrefRowCount(4);
        notesArea.setWrapText(true);

        VBox content = new VBox(10,
                localized(new Label(), "ui.runName"), nameField,
                localized(new Label(), "ui.notes"), notesArea
        );
        content.setPrefWidth(400);
        dialog.getDialogPane().setContent(content);

        Button saveBtn = (Button) dialog.getDialogPane().lookupButton(saveBtnType);
        bind(saveBtn.textProperty(), "ui.save");
        saveBtn.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            String name = nameField.getText();
            String notes = notesArea.getText();
            UiHelper.submitDialog(dialog, () -> {
                simulationRunService.updateRunDetails(run.getId(), name, notes);
                return true;
            }, "ui.couldNotUpdateTheRun");
        });

        dialog.setResultConverter(button -> null);

        return dialog.showAndWait().orElse(false);
    }
}
