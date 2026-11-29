package com.motuslab.ui.component;

import com.motuslab.ui.UiHelper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;

public class RightToolBar extends VBox {

    private final Button inspectorBtn;
    private final FontIcon inspectorIcon;

    public RightToolBar(Runnable onToggleInspector) {
        super(6);
        getStyleClass().add("ml-tool-strip");
        setAlignment(Pos.TOP_CENTER);

        inspectorIcon = UiHelper.icon(Feather.SLIDERS, 17);
        inspectorBtn = new Button("", inspectorIcon);
        inspectorBtn.getStyleClass().add("ml-tool-strip-btn");
        inspectorBtn.setFocusTraversable(true);
        bind(inspectorBtn.accessibleTextProperty(), "inspector.tooltip");
        inspectorBtn.setTooltip(localized(new Tooltip(), "inspector.tooltip"));
        inspectorBtn.setOnAction(e -> onToggleInspector.run());

        getChildren().add(inspectorBtn);
    }

    public void setInspectorOpen(boolean open) {
        inspectorBtn.getStyleClass().remove("ml-tool-strip-btn-active");
        inspectorIcon.getStyleClass().remove("ml-icon-accent");
        if (open) {
            inspectorBtn.getStyleClass().add("ml-tool-strip-btn-active");
            inspectorIcon.getStyleClass().add("ml-icon-accent");
        }
    }
}
