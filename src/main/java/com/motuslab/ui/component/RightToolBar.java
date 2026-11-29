package com.motuslab.ui.component;

import com.motuslab.ui.UiHelper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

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
        String inspectorLabel = "Parametreler Paneli (Ctrl+I)";
        inspectorBtn.setAccessibleText(inspectorLabel);
        inspectorBtn.setTooltip(new Tooltip(inspectorLabel));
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
