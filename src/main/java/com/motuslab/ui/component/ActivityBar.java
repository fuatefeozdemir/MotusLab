package com.motuslab.ui.component;

import com.motuslab.ui.UiHelper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;

public class ActivityBar extends VBox {

    public enum Item {
        EXPLORER,
        DRAWER
    }

    private final Map<Item, Button> buttons = new EnumMap<>(Item.class);
    private final Map<Item, FontIcon> icons = new EnumMap<>(Item.class);

    public ActivityBar(Consumer<Item> onSelect) {
        super(6);
        getStyleClass().add("ml-tool-strip");
        setAlignment(Pos.TOP_CENTER);

        addItem(Item.EXPLORER, Feather.FOLDER, "ui.explorerPanelCtrlb", onSelect);
        addItem(Item.DRAWER, Feather.DATABASE, "ui.dataAndAuditPanelCtrlj", onSelect);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(
                buttons.get(Item.EXPLORER),
                spacer,
                buttons.get(Item.DRAWER)
        );
    }

    public void setExplorerOpen(boolean open) {
        setButtonState(Item.EXPLORER, open);
    }

    public void setDrawerOpen(boolean open) {
        setButtonState(Item.DRAWER, open);
    }

    private void setButtonState(Item item, boolean active) {
        Button btn = buttons.get(item);
        FontIcon icon = icons.get(item);
        if (btn == null || icon == null) {
            return;
        }
        btn.getStyleClass().remove("ml-tool-strip-btn-active");
        icon.getStyleClass().remove("ml-icon-accent");
        if (active) {
            btn.getStyleClass().add("ml-tool-strip-btn-active");
            icon.getStyleClass().add("ml-icon-accent");
        }
    }

    private void addItem(Item item, Feather feather, String tooltipText, Consumer<Item> onSelect) {
        FontIcon icon = UiHelper.icon(feather, 17);
        Button btn = new Button("", icon);
        btn.getStyleClass().add("ml-tool-strip-btn");
        btn.setFocusTraversable(true);
        bind(btn.accessibleTextProperty(), tooltipText);
        btn.setTooltip(localized(new Tooltip(), tooltipText));
        btn.setOnAction(e -> onSelect.accept(item));

        buttons.put(item, btn);
        icons.put(item, icon);
    }
}
