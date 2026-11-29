package com.motuslab.ui.dialog;

import com.motuslab.service.AppPreferences;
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

public final class SettingsDialog {

    private SettingsDialog() {}

    public static void show(Window owner, AppPreferences preferences, Runnable resetLayout, Runnable updatePlayback) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Ayarlar");
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        UiHelper.styleDialog(dialog);

        ComboBox<String> theme = new ComboBox<>();
        theme.getItems().setAll("Açık", "Koyu");
        theme.setValue(preferences.theme() == Theme.DARK ? "Koyu" : "Açık");
        theme.setOnAction(event -> {
            Theme selected = "Koyu".equals(theme.getValue()) ? Theme.DARK : Theme.LIGHT;
            preferences.setTheme(selected);
            UiTheme.apply(selected);
        });
        ComboBox<String> language = new ComboBox<>();
        language.getItems().setAll("TR", "EN");
        language.setValue("TR");
        language.setDisable(true);
        Label languageNote = new Label("İngilizce çeviri hazırlanıyor.");
        languageNote.getStyleClass().add("ml-text-secondary");
        VBox general = section("Genel", row("Tema", theme), row("Dil", language), languageNote);

        CheckBox resume = new CheckBox("Açılışta son deneye dön");
        resume.setSelected(preferences.resumeOnStartup());
        resume.setOnAction(event -> preferences.setResumeOnStartup(resume.isSelected()));
        Button reset = new Button("Panel Yerleşimini Sıfırla");
        reset.getStyleClass().add("ml-btn-secondary");
        Label resetFeedback = new Label();
        UiHelper.clearFeedback(resetFeedback);
        reset.setOnAction(event -> {
            resetLayout.run();
            UiHelper.setFeedback(resetFeedback, "Panel yerleşimi sıfırlandı.", false);
        });
        VBox workspace = section("Çalışma Alanı", resume, reset, resetFeedback);

        ComboBox<PlaybackSpeed> speed = new ComboBox<>();
        speed.getItems().setAll(PlaybackSpeed.values());
        speed.setValue(preferences.playbackSpeed());
        speed.setOnAction(event -> {
            preferences.setPlaybackSpeed(speed.getValue());
            updatePlayback.run();
        });
        CheckBox equalAxes = new CheckBox("2B sahnede eşit eksen ölçeği");
        equalAxes.setSelected(preferences.equalAxes());
        equalAxes.setOnAction(event -> {
            preferences.setEqualAxes(equalAxes.isSelected());
            updatePlayback.run();
        });
        CheckBox csvFolder = new CheckBox("Son CSV klasörünü hatırla");
        csvFolder.setSelected(preferences.rememberCsvFolder());
        csvFolder.setOnAction(event -> preferences.setRememberCsvFolder(csvFolder.isSelected()));
        VBox analysis = section("Analiz ve Dışa Aktarma", row("Varsayılan oynatma hızı", speed), equalAxes, csvFolder);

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
        Label heading = new Label(title);
        heading.getStyleClass().add("ml-section-title");
        VBox section = new VBox(10, heading);
        section.getChildren().addAll(controls);
        section.getStyleClass().add("ml-card");
        return section;
    }

    private static HBox row(String title, Node control) {
        Label label = new Label(title);
        label.setLabelFor(control);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10, label, spacer, control);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
