package com.motuslab.ui.component;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

public class StatusBar extends HBox {

    private final Label contextLabel = new Label("Hazır");
    private final Label detailLabel = new Label("");
    private final Label durationLabel = new Label("");

    public StatusBar() {
        super(10);
        getStyleClass().add("ml-status-bar");
        setAlignment(Pos.CENTER_LEFT);

        contextLabel.getStyleClass().add("ml-status-text");
        detailLabel.getStyleClass().add("ml-status-muted");
        durationLabel.getStyleClass().add("ml-status-muted");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label shortcutsLabel = new Label("F5: Çalıştır  ·  Ctrl+S: Kaydet  ·  Ctrl+B: Explorer  ·  Ctrl+J: Çıktı");
        shortcutsLabel.getStyleClass().add("ml-status-muted");

        getChildren().addAll(
                contextLabel,
                detailLabel,
                durationLabel,
                spacer,
                shortcutsLabel
        );
    }

    public void setContext(String context, String detail) {
        contextLabel.setText(context != null && !context.isBlank() ? context : "Hazır");
        detailLabel.setText(detail != null ? detail : "");
    }

    public void setLastDuration(long elapsedMs) {
        durationLabel.setText("· Son süre: " + elapsedMs + " ms");
    }

    public void clearLastDuration() {
        durationLabel.setText("");
    }

    public void clearContext() {
        contextLabel.setText("Hazır");
        detailLabel.setText("");
    }
}
