package com.motuslab.ui.experiment;

import com.motuslab.model.ExperimentParameter;
import com.motuslab.ui.UiHelper;

import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import org.kordamp.ikonli.feather.Feather;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.observe;
import static com.motuslab.ui.I18n.tr;
import static com.motuslab.ui.I18n.translateCode;

final class ExperimentParameterEditor extends VBox {

    private static final PseudoClass MODIFIED = PseudoClass.getPseudoClass("modified");
    private static final PseudoClass INVALID = PseudoClass.getPseudoClass("invalid");

    private final Label unsavedLabel = localized(new Label(), "ui.unsavedChanges");
    private final Map<Integer, ParameterInput> parameterInputs = new LinkedHashMap<>();
    private final Map<Integer, String> savedParameterTexts = new LinkedHashMap<>();

    private record ParameterInput(ExperimentParameter parameter, TextField field, VBox row, Label error) {}

    private final Runnable onValidityChanged;
    private Button saveBtn;
    private Button revertBtn;
    private boolean parametersValid = true;
    private boolean savingParameters;

    ExperimentParameterEditor(List<ExperimentParameter> params, boolean canEdit,
                              Runnable onClose, Runnable onSave, Runnable onValidityChanged) {
        this.onValidityChanged = onValidityChanged;
        unsavedLabel.getStyleClass().add("ml-unsaved-indicator");
        setUnsavedVisible(false);
        observe(this, this::refreshParameterState);

        Label kicker = localized(new Label(), "inspector.title");
        kicker.getStyleClass().add("ml-inspector-kicker");

        Region spHeader = new Region();
        HBox.setHgrow(spHeader, Priority.ALWAYS);

        Button closeBtn = new Button("", UiHelper.icon(Feather.X, 14));
        closeBtn.getStyleClass().add("ml-icon-btn");
        closeBtn.setFocusTraversable(false);
        closeBtn.setTooltip(localized(new Tooltip(), "ui.hidePanelCtrli"));
        closeBtn.setOnAction(e -> onClose.run());

        HBox header = new HBox(8, kicker, spHeader, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("ml-panel-header");

        VBox listBox = new VBox(12);
        listBox.setPadding(new Insets(12, 10, 12, 10));

        for (ExperimentParameter param : params) {
            Label nameLabel = new Label();
            bind(nameLabel.textProperty(), () -> translateCode("parameter", param.getParameterCode(), param.getParameterName()));
            nameLabel.getStyleClass().add("ml-text-bold");
            nameLabel.setWrapText(true);
            nameLabel.setMinWidth(0);
            nameLabel.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(nameLabel, Priority.ALWAYS);

            Label unitLabel = new Label(param.getUnit() != null && !param.getUnit().isBlank() ? param.getUnit() : "");
            unitLabel.getStyleClass().addAll("ml-text-muted", "ml-mono");
            unitLabel.setManaged(!unitLabel.getText().isEmpty());

            TextField valueField = new TextField(String.valueOf(param.getValue()));
            valueField.getStyleClass().add("ml-mono");
            valueField.setPrefWidth(88);
            valueField.setMinWidth(64);
            valueField.setAlignment(Pos.CENTER_RIGHT);
            valueField.setEditable(canEdit);
            nameLabel.setLabelFor(valueField);

            HBox topRow = new HBox(6, nameLabel, unitLabel, valueField);
            topRow.setAlignment(Pos.CENTER_LEFT);
            if (canEdit) {
                Button defaultBtn = new Button("", UiHelper.icon(Feather.ROTATE_CCW, 13));
                defaultBtn.getStyleClass().addAll("ml-icon-btn", "ml-param-reset");
                defaultBtn.setTooltip(localized(new Tooltip(), "parameter.reset"));
                bind(defaultBtn.accessibleTextProperty(), () -> tr("parameter.resetFor",
                        translateCode("parameter", param.getParameterCode(), param.getParameterName())));
                defaultBtn.setOnAction(e -> {
                    valueField.requestFocus();
                    valueField.setText(Double.toString(param.getDefaultValue()));
                });
                defaultBtn.visibleProperty().bind(Bindings.createBooleanBinding(
                        () -> parseParameterValue(valueField.getText()) != param.getDefaultValue(),
                        valueField.textProperty()));
                topRow.getChildren().add(defaultBtn);
            }

            VBox itemBox = new VBox(6, topRow);
            itemBox.getStyleClass().add("ml-param-row");
            Label errorLabel = new Label();
            errorLabel.getStyleClass().addAll("ml-feedback-error", "ml-param-error");
            errorLabel.setWrapText(true);
            errorLabel.setVisible(false);
            errorLabel.managedProperty().bind(errorLabel.visibleProperty());

            Double min = param.getMinValue();
            Double max = param.getMaxValue();
            if (min != null && max != null && max > min) {
                double clamped = Math.max(min, Math.min(max, param.getValue()));
                Slider slider = new Slider(min, max, clamped);
                slider.setDisable(!canEdit);

                boolean[] syncing = {false};
                slider.valueProperty().addListener((obs, oldV, newV) -> {
                    if (!syncing[0]) {
                        syncing[0] = true;
                        valueField.setText(formatSliderValue(newV.doubleValue(), min, max));
                        syncing[0] = false;
                    }
                });
                valueField.textProperty().addListener((obs, oldV, newV) -> {
                    if (!syncing[0]) {
                        double parsed = parseParameterValue(newV);
                        if (parsed >= min && parsed <= max) {
                            syncing[0] = true;
                            slider.setValue(parsed);
                            syncing[0] = false;
                        }
                    }
                });

                Label minLbl = new Label(String.valueOf(min));
                minLbl.getStyleClass().addAll("ml-text-muted", "ml-mono");
                Region rSp = new Region();
                HBox.setHgrow(rSp, Priority.ALWAYS);
                Label maxLbl = new Label(String.valueOf(max));
                maxLbl.getStyleClass().addAll("ml-text-muted", "ml-mono");

                itemBox.getChildren().addAll(slider, new HBox(minLbl, rSp, maxLbl));
            } else {
                String range = formatRange(min, max);
                if (!range.isEmpty()) {
                    Label rangeLabel = new Label(range);
                    rangeLabel.getStyleClass().addAll("ml-text-muted", "ml-mono");
                    itemBox.getChildren().add(rangeLabel);
                }
            }

            parameterInputs.put(param.getParameterDefinitionId(), new ParameterInput(param, valueField, itemBox, errorLabel));
            if (canEdit) {
                itemBox.getChildren().add(errorLabel);
                valueField.textProperty().addListener((obs, oldValue, newValue) -> refreshParameterState());
            }
            listBox.getChildren().add(itemBox);
        }

        ScrollPane paramScroll = new ScrollPane(listBox);
        paramScroll.setFitToWidth(true);
        paramScroll.getStyleClass().add("ml-scroll-pane");
        VBox.setVgrow(paramScroll, Priority.ALWAYS);

        getChildren().addAll(header, paramScroll);
        getStyleClass().addAll("ml-island", "ml-inspector");
        setMinWidth(240);
        setPrefWidth(300);
        setMaxWidth(420);

        if (canEdit) {
            saveBtn = localized(new Button("", UiHelper.icon(Feather.SAVE, 14)), "ui.saveParameters");
            saveBtn.getStyleClass().add("ml-btn-secondary");
            saveBtn.setGraphicTextGap(6);
            saveBtn.setMaxWidth(Double.MAX_VALUE);
            saveBtn.setOnAction(e -> onSave.run());

            revertBtn = localized(new Button(), "ui.revertToSaved");
            revertBtn.getStyleClass().add("ml-btn-secondary");
            revertBtn.setMaxWidth(Double.MAX_VALUE);
            revertBtn.setOnAction(e -> revertParameters());

            VBox footer = new VBox(6, unsavedLabel, saveBtn, revertBtn);
            footer.setPadding(new Insets(8, 10, 10, 10));
            getChildren().add(footer);
        }
    }

    void markParametersSaved(Map<Integer, String> submittedTexts) {
        savedParameterTexts.clear();
        savedParameterTexts.putAll(submittedTexts);
        refreshParameterState();
    }

    Map<Integer, String> getParameterTexts() {
        Map<Integer, String> texts = new LinkedHashMap<>();
        parameterInputs.forEach((id, input) -> texts.put(id, input.field().getText()));
        return texts;
    }

    Map<Integer, String> getParameterDraft() {
        Map<Integer, String> draft = new LinkedHashMap<>();
        parameterInputs.forEach((id, input) -> {
            String text = input.field().getText();
            if (input.field().isEditable() && isParameterChanged(id, text)) {
                draft.put(id, text);
            }
        });
        return draft;
    }

    void restoreParameterDraft(Map<Integer, String> draft) {
        draft.forEach((id, text) -> {
            ParameterInput input = parameterInputs.get(id);
            if (input != null && input.field().isEditable()) {
                input.field().setText(text);
            }
        });
    }

    private void setUnsavedVisible(boolean visible) {
        unsavedLabel.setVisible(visible);
        unsavedLabel.setManaged(visible);
    }

    private boolean isParameterChanged(int id, String text) {
        String saved = savedParameterTexts.get(id);
        return saved != null && !saved.equals(text) && parseParameterValue(text) != parseParameterValue(saved);
    }

    private void refreshParameterState() {
        boolean changed = false;
        parametersValid = true;
        for (var entry : parameterInputs.entrySet()) {
            ParameterInput input = entry.getValue();
            if (!input.field().isEditable()) {
                continue;
            }
            String text = input.field().getText();
            boolean modified = isParameterChanged(entry.getKey(), text);
            String problem = validateParameterValue(input.parameter(), parseParameterValue(text));
            input.row().pseudoClassStateChanged(MODIFIED, modified);
            input.field().pseudoClassStateChanged(INVALID, problem != null);
            input.error().setText(problem);
            input.error().setVisible(problem != null);
            changed |= modified;
            parametersValid &= problem == null;
        }
        setUnsavedVisible(changed);
        updateSaveActions();
        onValidityChanged.run();
    }

    private void revertParameters() {
        restoreParameterDraft(savedParameterTexts);
    }

    private static double parseParameterValue(String text) {
        if (text == null) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private static String validateParameterValue(ExperimentParameter parameter, double value) {
        if (!Double.isFinite(value)) {
            return tr("parameter.invalidNumber");
        }
        Double min = parameter.getMinValue();
        Double max = parameter.getMaxValue();
        String unit = parameter.getUnit();
        String suffix = unit == null || unit.isBlank() ? "" : " " + unit;
        if (min != null && max != null && (value < min || value > max)) {
            return tr("parameter.range", min, max + suffix);
        }
        if (min != null && value < min) {
            return tr("parameter.minimum", min + suffix);
        }
        if (max != null && value > max) {
            return tr("parameter.maximum", max + suffix);
        }
        return null;
    }

    Map<Integer, Double> readParameterValues() {
        Map<Integer, Double> values = new LinkedHashMap<>();
        parameterInputs.forEach((id, input) -> values.put(id, parseParameterValue(input.field().getText())));
        return values;
    }

    boolean isValid() {
        return parametersValid;
    }

    void focusFirstInvalidField() {
        parameterInputs.values().stream().filter(input -> input.error().isVisible()).findFirst()
                .ifPresent(input -> input.field().requestFocus());
    }

    void setSaving(boolean saving) {
        savingParameters = saving;
        updateSaveActions();
    }

    private void updateSaveActions() {
        if (saveBtn != null) {
            saveBtn.setDisable(savingParameters || !parametersValid);
        }
        if (revertBtn != null) {
            revertBtn.setDisable(savingParameters || !unsavedLabel.isVisible());
        }
    }

    private static String formatSliderValue(double value, double min, double max) {
        boolean highPrecision = (min > 0 && min < 0.01) || (max - min) <= 10.0;
        String formatted = String.format(Locale.US, highPrecision ? "%.4f" : "%.2f", value);
        double rounded = parseParameterValue(formatted);
        if (rounded < min || rounded > max) {
            return Double.toString(value);
        }
        if (formatted.contains(".")) {
            formatted = formatted.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return formatted.equals("-0") ? "0" : formatted;
    }

    private static String formatRange(Double min, Double max) {
        if (min != null && max != null) return "[" + min + " .. " + max + "]";
        if (min != null) return "[>= " + min + "]";
        if (max != null) return "[<= " + max + "]";
        return "";
    }
}
