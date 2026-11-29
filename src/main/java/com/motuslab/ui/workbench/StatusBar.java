package com.motuslab.ui.workbench;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.function.Supplier;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;

public class StatusBar extends HBox {

    private final Label contextLabel = localized(new Label(), "workspace.ready");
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

        Label shortcutsLabel = localized(new Label(), "ui.f5RunCtrlsSaveCtrlbExplorerCtrlj");
        shortcutsLabel.getStyleClass().add("ml-status-muted");

        getChildren().addAll(
                contextLabel,
                detailLabel,
                durationLabel,
                spacer,
                shortcutsLabel
        );
    }

    public void setContext(Supplier<String> context, Supplier<String> detail) {
        bind(contextLabel.textProperty(), context);
        bind(detailLabel.textProperty(), detail);
    }

    public void setLastDuration(long elapsedMs) {
        bind(durationLabel.textProperty(), "workspace.duration", elapsedMs);
    }

    public void clearLastDuration() {
        durationLabel.textProperty().unbind();
        durationLabel.setText("");
    }

    public void clearContext() {
        setContext(message("workspace.ready"), () -> "");
    }
}
