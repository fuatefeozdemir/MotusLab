package com.motuslab.ui.component;

import com.motuslab.model.User;
import com.motuslab.ui.UiHelper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.feather.Feather;

public class StatusBar extends HBox {

    private final Label contextLabel = new Label("Hazır");
    private final Label detailLabel = new Label("");
    private final Button drawerToggleBtn = new Button("Çıktı / Veri", UiHelper.icon(Feather.TERMINAL, 12));

    public StatusBar(User currentUser, Runnable onToggleDrawer) {
        super(10);
        getStyleClass().add("ml-status-bar");
        setAlignment(Pos.CENTER_LEFT);

        Region dbDot = new Region();
        dbDot.getStyleClass().addAll("ml-status-dot", "ml-dot-completed");

        Label dbLabel = new Label("PostgreSQL");
        dbLabel.getStyleClass().add("ml-status-text");

        HBox dbBox = new HBox(6, dbDot, dbLabel);
        dbBox.setAlignment(Pos.CENTER_LEFT);

        contextLabel.getStyleClass().add("ml-status-text");
        detailLabel.getStyleClass().add("ml-status-muted");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        drawerToggleBtn.getStyleClass().add("ml-status-btn");
        drawerToggleBtn.setFocusTraversable(false);
        drawerToggleBtn.setGraphicTextGap(5);
        drawerToggleBtn.setTooltip(new Tooltip("Alt Paneli Aç/Kapat"));
        drawerToggleBtn.setOnAction(e -> onToggleDrawer.run());

        Label userLabel = new Label("@" + currentUser.getUsername() + " · " + currentUser.getRoleName());
        userLabel.getStyleClass().add("ml-status-text");

        getChildren().addAll(
                dbBox,
                sep(),
                contextLabel,
                detailLabel,
                spacer,
                drawerToggleBtn,
                sep(),
                userLabel
        );
    }

    public void setDrawerOpen(boolean open) {
        drawerToggleBtn.getStyleClass().remove("ml-status-btn-active");
        if (open) {
            drawerToggleBtn.getStyleClass().add("ml-status-btn-active");
        }
    }

    public void setContext(String context, String detail) {
        contextLabel.setText(context != null && !context.isBlank() ? context : "Hazır");
        detailLabel.setText(detail != null ? detail : "");
    }

    public void clearContext() {
        contextLabel.setText("Hazır");
        detailLabel.setText("");
    }

    private static Label sep() {
        Label l = new Label("|");
        l.getStyleClass().add("ml-status-sep");
        return l;
    }
}