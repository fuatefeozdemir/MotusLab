package com.motuslab.ui.dialog;

import com.motuslab.model.Experiment;
import com.motuslab.model.ExperimentMember;
import com.motuslab.service.ExperimentMemberService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.cells;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.translateCode;

public final class ShareExperimentDialog {

    private ShareExperimentDialog() {
    }

    public static void show(Experiment experiment, ExperimentMemberService memberService) {
        Dialog<Void> dialog = new Dialog<>();
        bind(dialog.titleProperty(), "ui.shareExperiment");
        bind(dialog.headerTextProperty(), "experiment.members", experiment.getTitle());
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        UiHelper.styleDialog(dialog);

        Label feedback = new Label();
        feedback.setWrapText(true);
        UiHelper.clearFeedback(feedback);

        ListView<ExperimentMember> memberListView = new ListView<>();
        memberListView.setPrefHeight(200);

        Runnable refreshMembers = () -> {
            dialog.getDialogPane().getContent().setDisable(true);
            UiTasks.run(() -> memberService.getMembers(experiment.getId()), members -> {
                if (dialog.isShowing()) {
                    memberListView.setItems(FXCollections.observableArrayList(members));
                    dialog.getDialogPane().getContent().setDisable(false);
                }
            }, error -> showError(dialog, feedback, error));
        };

        memberListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ExperimentMember item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label userLabel = new Label("@" + item.getUsername());
                    userLabel.getStyleClass().add("ml-text-bold");

                    Label permBadge = new Label();
                    bind(permBadge.textProperty(), () -> translateCode("role", item.getPermission(), item.getPermission()));
                    permBadge.getStyleClass().add("ml-badge");

                    Region spacer = new Region();
                    HBox.setHgrow(spacer, Priority.ALWAYS);

                    Button removeBtn = localized(new Button(), "ui.remove");
                    removeBtn.getStyleClass().add("ml-btn-danger");
                    removeBtn.setOnAction(e -> updateMembers(dialog, feedback,
                            () -> memberService.removeMember(experiment.getId(), item.getUserId()),
                            () -> {
                                UiHelper.setFeedback(feedback, message("experiment.memberRemoved", item.getUsername()), false);
                                refreshMembers.run();
                            }));

                    HBox row = new HBox(10, userLabel, permBadge, spacer, removeBtn);
                    row.setAlignment(Pos.CENTER_LEFT);
                    setGraphic(row);
                }
            }
        });

        TextField usernameField = new TextField();
        bind(usernameField.promptTextProperty(), "account.usernamePrompt");
        HBox.setHgrow(usernameField, Priority.ALWAYS);

        ComboBox<String> permBox = new ComboBox<>(FXCollections.observableArrayList("VIEW", "RUN", "EDIT"));
        cells(permBox, role -> translateCode("role", role, role));
        permBox.getSelectionModel().select("VIEW");

        Button addBtn = localized(new Button(), "ui.addUpdate");
        addBtn.getStyleClass().add("ml-btn-primary");
        addBtn.setOnAction(e -> {
            String username = usernameField.getText();
            String permission = permBox.getValue();
            updateMembers(dialog, feedback,
                    () -> memberService.addOrUpdateMember(experiment.getId(), username, permission),
                    () -> {
                        usernameField.clear();
                        UiHelper.setFeedback(feedback, message("ui.memberAccessSaved"), false);
                        refreshMembers.run();
                    });
        });

        HBox addRow = new HBox(8, usernameField, permBox, addBtn);
        addRow.setAlignment(Pos.CENTER_LEFT);

        Label addTitle = localized(new Label(), "ui.addAMemberOrUpdateAccess");
        addTitle.getStyleClass().add("ml-text-bold");
        Label listTitle = localized(new Label(), "ui.currentMembers");
        listTitle.getStyleClass().add("ml-text-bold");

        VBox content = new VBox(12, addTitle, addRow, feedback, new Separator(), listTitle, memberListView);
        content.setPrefWidth(460);
        dialog.getDialogPane().setContent(content);

        dialog.setOnShown(event -> refreshMembers.run());
        dialog.showAndWait();
    }

    private static void updateMembers(Dialog<Void> dialog, Label feedback, Runnable work, Runnable onSuccess) {
        dialog.getDialogPane().getContent().setDisable(true);
        UiTasks.run(() -> {
            work.run();
            return null;
        }, ignored -> {
            if (dialog.isShowing()) {
                onSuccess.run();
            }
        }, error -> showError(dialog, feedback, error));
    }

    private static void showError(Dialog<Void> dialog, Label feedback, Throwable error) {
        if (dialog.isShowing()) {
            dialog.getDialogPane().getContent().setDisable(false);
            UiHelper.setFeedback(feedback, () -> UiTasks.errorMessage(error), true);
        }
    }
}
