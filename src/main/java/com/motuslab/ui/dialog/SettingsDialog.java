package com.motuslab.ui.dialog;

import com.motuslab.service.AppPreferences;
import com.motuslab.service.AppPreferences.Language;
import com.motuslab.service.AppPreferences.PlaybackSpeed;
import com.motuslab.service.AppPreferences.Theme;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTheme;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.cells;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.useLanguage;

public final class SettingsDialog {

    private SettingsDialog() {}

    public static void show(Window owner, AppPreferences preferences, Runnable resetLayout, Runnable updatePlayback) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        bind(dialog.titleProperty(), "settings.title");
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        UiHelper.styleDialog(dialog);

        ComboBox<Theme> theme = new ComboBox<>();
        theme.getItems().setAll(Theme.values());
        cells(theme, option -> tr(option == Theme.DARK ? "theme.dark" : "theme.light"));
        theme.setValue(preferences.theme());
        theme.setOnAction(event -> {
            Theme selected = theme.getValue();
            preferences.setTheme(selected);
            UiTheme.apply(selected);
        });
        ComboBox<Language> language = new ComboBox<>();
        language.getItems().setAll(Language.values());
        language.setValue(preferences.language());
        language.setOnAction(event -> {
            Language selected = language.getValue();
            preferences.setLanguage(selected);
            useLanguage(selected);
        });
        VBox general = section("settings.general", row("settings.theme", theme), row("settings.language", language));

        CheckBox resume = localized(new CheckBox(), "ui.resumeLastExperimentAtStartup");
        resume.setSelected(preferences.resumeOnStartup());
        resume.setOnAction(event -> preferences.setResumeOnStartup(resume.isSelected()));
        Button reset = localized(new Button(), "ui.resetPanelLayout");
        reset.getStyleClass().add("ml-btn-secondary");
        Label resetFeedback = new Label();
        UiHelper.clearFeedback(resetFeedback);
        reset.setOnAction(event -> {
            resetLayout.run();
            UiHelper.setFeedback(resetFeedback, message("ui.panelLayoutReset"), false);
        });
        VBox workspace = section("workspace.title", resume, reset, resetFeedback);

        ComboBox<PlaybackSpeed> speed = new ComboBox<>();
        speed.getItems().setAll(PlaybackSpeed.values());
        speed.setValue(preferences.playbackSpeed());
        speed.setOnAction(event -> {
            preferences.setPlaybackSpeed(speed.getValue());
            updatePlayback.run();
        });
        CheckBox equalAxes = localized(new CheckBox(), "ui.useEqualAxisScalingIn2d");
        equalAxes.setSelected(preferences.equalAxes());
        equalAxes.setOnAction(event -> {
            preferences.setEqualAxes(equalAxes.isSelected());
            updatePlayback.run();
        });
        CheckBox csvFolder = localized(new CheckBox(), "ui.rememberLastCsvFolder");
        csvFolder.setSelected(preferences.rememberCsvFolder());
        csvFolder.setOnAction(event -> preferences.setRememberCsvFolder(csvFolder.isSelected()));
        VBox analysis = section("ui.analysisAndExport", row("ui.defaultPlaybackSpeed", speed), equalAxes, csvFolder);

        ScrollPane scroll = new ScrollPane(new VBox(12, general, workspace, analysis));
        scroll.getStyleClass().add("ml-scroll-pane");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportWidth(400);
        scroll.setPrefViewportHeight(440);
        dialog.getDialogPane().setContent(scroll);
        dialog.showAndWait();
    }

    private static VBox section(String title, Node... controls) {
        Label heading = localized(new Label(), title);
        heading.getStyleClass().add("ml-section-title");
        VBox section = new VBox(10, heading);
        section.getChildren().addAll(controls);
        section.getStyleClass().add("ml-card");
        return section;
    }

    private static HBox row(String title, Node control) {
        Label label = localized(new Label(), title);
        label.setLabelFor(control);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10, label, spacer, control);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
