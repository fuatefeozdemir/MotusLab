package com.motuslab.ui.component;

import com.motuslab.service.AppPreferences.PlaybackSpeed;
import com.motuslab.ui.UiTheme;

import com.motuslab.model.Experiment;
import com.motuslab.model.RunSample;
import com.motuslab.model.SimulationRun;
import com.motuslab.ui.UiHelper;
import javafx.animation.AnimationTimer;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import org.kordamp.ikonli.feather.Feather;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import static com.motuslab.ui.I18n.bind;
import static com.motuslab.ui.I18n.localized;
import static com.motuslab.ui.I18n.message;
import static com.motuslab.ui.I18n.observe;
import static com.motuslab.ui.I18n.runName;

public class PlaybackPane extends BorderPane {

    private static final double PAD_LEFT = 56;
    private static final double PAD_RIGHT = 32;
    private static final double PAD_TOP = 28;
    private static final double PAD_BOTTOM = 42;
    private static final Supplier<String> NO_RUN_MESSAGE = message("playback.empty");

    private final Canvas backgroundCanvas = new Canvas();
    private final Canvas pathCanvas = new Canvas();
    private final Canvas motionCanvas = new Canvas();
    private final List<Canvas> layers = List.of(backgroundCanvas, pathCanvas, motionCanvas);
    private final Pane canvasHolder = new Pane() {
        @Override
        protected void layoutChildren() {
            resizeCanvases(getWidth(), getHeight());
        }
    };

    private final Label titleLabel = localized(new Label(), "playback.title");
    private final Label telemetryLabel = localized(new Label(), "playback.empty");

    private final Button playPauseBtn = localized(new Button("", UiHelper.icon(Feather.PLAY, 14, "ml-icon-light")), "playback.play");
    private final Button resetBtn = new Button("", UiHelper.icon(Feather.ROTATE_CCW, 14));
    private final Button stepBackBtn = new Button("", UiHelper.icon(Feather.SKIP_BACK, 14));
    private final Button stepForwardBtn = new Button("", UiHelper.icon(Feather.SKIP_FORWARD, 14));
    private final Slider scrubber = new Slider(0, 1, 0);
    private final Label timeLabel = new Label();
    private final ToggleButton equalScaleBtn = localized(new ToggleButton(), "ui.equalAxisScaling");
    private final ComboBox<String> speedBox = new ComboBox<>(
            FXCollections.observableArrayList("0.25x", "0.5x", "1x", "2x")
    );
    private PlaybackSpeed defaultSpeed = PlaybackSpeed.NORMAL;
    private boolean defaultEqualAxes;

    private List<RunSample> samples = List.of();
    private boolean is2D = false;
    private double minX, maxX, minY, maxY;
    private double maxSpeed = 1.0;
    private double[] screenX = new double[0];
    private double[] screenY = new double[0];
    private int drawnPathIndex;
    private UiTheme.CanvasColors colors;
    private Supplier<String> emptyMessage = NO_RUN_MESSAGE;

    private int currentIndex = 0;
    private double simTime = 0.0;
    private boolean playing = false;
    private boolean updatingSlider = false;
    private long lastFrameNs = 0L;

    private final AnimationTimer timer = new AnimationTimer() {
        @Override
        public void handle(long now) {
            if (!playing || samples.size() < 2) {
                return;
            }
            if (lastFrameNs == 0L) {
                lastFrameNs = now;
                return;
            }
            double dtSec = (now - lastFrameNs) / 1_000_000_000.0;
            lastFrameNs = now;

            int previousIndex = currentIndex;
            simTime += dtSec * getSpeedMultiplier();
            double endTime = samples.getLast().getTimeSeconds();
            if (simTime >= endTime) {
                simTime = endTime;
                currentIndex = samples.size() - 1;
                pause();
            } else {
                while (currentIndex < samples.size() - 1
                        && samples.get(currentIndex + 1).getTimeSeconds() <= simTime) {
                    currentIndex++;
                }
            }
            if (currentIndex != previousIndex) {
                syncScrubberAndDraw();
            }
        }
    };

    public PlaybackPane() {
        getStyleClass().add("ml-playback-pane");
        setPadding(new Insets(16, 20, 16, 20));

        // --- Üst Bilgi Şeridi ---
        titleLabel.getStyleClass().add("ml-section-title");
        telemetryLabel.getStyleClass().add("ml-coord-readout");

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        HBox topBar = new HBox(12, titleLabel, topSpacer, telemetryLabel);
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setPadding(new Insets(0, 0, 12, 0));
        setTop(topBar);

        // --- Merkez Canvas ---
        canvasHolder.getStyleClass().add("ml-playback-stage");
        layers.forEach(layer -> layer.setManaged(false));
        canvasHolder.getChildren().addAll(layers);
        setCenter(canvasHolder);

        // --- Alt Kontrol Çubuğu ---
        playPauseBtn.getStyleClass().add("ml-btn-primary");
        playPauseBtn.setGraphicTextGap(6);
        playPauseBtn.setDisable(true);
        playPauseBtn.setOnAction(e -> togglePlay());

        resetBtn.getStyleClass().add("ml-btn-secondary");
        resetBtn.setTooltip(localized(new Tooltip(), "ui.rewind"));
        bind(resetBtn.accessibleTextProperty(), "ui.rewind");
        resetBtn.setDisable(true);
        resetBtn.setOnAction(e -> reset());

        configureStepButton(stepBackBtn, "ui.stepBackOneSample", -1);
        configureStepButton(stepForwardBtn, "ui.stepForwardOneSample", 1);

        scrubber.setDisable(true);
        HBox.setHgrow(scrubber, Priority.ALWAYS);
        scrubber.valueProperty().addListener((obs, o, n) -> {
            if (updatingSlider || samples.isEmpty()) {
                return;
            }
            currentIndex = Math.max(0, Math.min(samples.size() - 1, (int) Math.round(n.doubleValue())));
            simTime = samples.get(currentIndex).getTimeSeconds();
            updateTimeline();
            drawFrame();
        });
        timeLabel.getStyleClass().addAll("ml-mono", "ml-text-secondary");
        timeLabel.setMinWidth(Region.USE_PREF_SIZE);

        speedBox.getSelectionModel().select(PlaybackSpeed.NORMAL.toString());
        speedBox.setPrefWidth(82);

        equalScaleBtn.getStyleClass().add("ml-mode-btn");
        equalScaleBtn.setTooltip(localized(new Tooltip(), "ui.oneMetreHasTheSameLengthOn"));
        equalScaleBtn.managedProperty().bind(equalScaleBtn.visibleProperty());
        equalScaleBtn.setVisible(false);
        equalScaleBtn.selectedProperty().addListener((obs, oldValue, selected) -> redrawLayers());

        HBox transport = new HBox(6, playPauseBtn, resetBtn, stepBackBtn, stepForwardBtn);
        transport.setAlignment(Pos.CENTER_LEFT);
        FlowPane playbackActions = new FlowPane(10, 8, transport, speedBox, equalScaleBtn);
        playbackActions.setAlignment(Pos.CENTER_LEFT);
        HBox timeline = new HBox(10, scrubber, timeLabel);
        timeline.setAlignment(Pos.CENTER_LEFT);
        VBox controls = new VBox(8, playbackActions, timeline);
        controls.getStyleClass().add("ml-card");
        updateTimeline();

        VBox bottomWrap = new VBox(controls);
        bottomWrap.setPadding(new Insets(12, 0, 0, 0));
        setBottom(bottomWrap);
        observe(this, () -> {
            if (samples.isEmpty()) {
                redrawLayers();
            }
        });
        UiTheme.observe(this, () -> {
            colors = UiTheme.canvasColors();
            redrawLayers();
        });
    }

    public void setDefaults(PlaybackSpeed speed, boolean equalAxes) {
        if (defaultSpeed.toString().equals(speedBox.getValue())) {
            speedBox.setValue(speed.toString());
        }
        if (equalScaleBtn.isSelected() == defaultEqualAxes) {
            equalScaleBtn.setSelected(equalAxes);
        }
        defaultSpeed = speed;
        defaultEqualAxes = equalAxes;
    }

    private void configureStepButton(Button button, String label, int offset) {
        button.getStyleClass().add("ml-btn-secondary");
        button.setTooltip(localized(new Tooltip(), label));
        bind(button.accessibleTextProperty(), label);
        button.setOnAction(event -> step(offset));
    }

    public void load(Experiment experiment, SimulationRun run, List<RunSample> runSamples) {
        if (experiment == null || run == null || runSamples == null || runSamples.isEmpty()) {
            clear();
            return;
        }

        stop();
        samples = runSamples;
        currentIndex = 0;
        simTime = samples.getFirst().getTimeSeconds();
        is2D = "PROJECTILE_2D".equals(experiment.getSimulationTypeCode())
                || samples.getFirst().getPositionY() != null;
        equalScaleBtn.setVisible(is2D);

        bind(titleLabel.textProperty(), () -> experiment.getTitle() + " — " + runName(run));
        telemetryLabel.textProperty().unbind();
        computeBounds();

        playPauseBtn.setDisable(samples.size() < 2);
        resetBtn.setDisable(samples.size() < 2);
        scrubber.setDisable(samples.size() < 2);
        updatingSlider = true;
        scrubber.setMax(Math.max(1, samples.size() - 1));
        scrubber.setValue(0);
        updatingSlider = false;
        updateTimeline();
        redrawLayers();
    }

    public void showMessage(Supplier<String> message) {
        if (samples.isEmpty() && emptyMessage.get().equals(message.get())) {
            return;
        }
        stop();
        samples = List.of();
        currentIndex = 0;
        equalScaleBtn.setVisible(false);
        emptyMessage = message;
        bind(titleLabel.textProperty(), "playback.title");
        bind(telemetryLabel.textProperty(), message);
        playPauseBtn.setDisable(true);
        resetBtn.setDisable(true);
        scrubber.setDisable(true);
        scrubber.setValue(0);
        updateTimeline();
        redrawLayers();
    }

    public void clear() {
        showMessage(NO_RUN_MESSAGE);
    }

    public void stop() {
        pause();
    }

    private void togglePlay() {
        if (playing) {
            pause();
        } else {
            if (currentIndex >= samples.size() - 1) {
                currentIndex = 0;
                simTime = samples.getFirst().getTimeSeconds();
                syncScrubberAndDraw();
            }
            playing = true;
            lastFrameNs = 0L;
            bind(playPauseBtn.textProperty(), "playback.pause");
            playPauseBtn.setGraphic(UiHelper.icon(Feather.PAUSE, 14, "ml-icon-light"));
            timer.start();
        }
    }

    private void pause() {
        playing = false;
        lastFrameNs = 0L;
        timer.stop();
        bind(playPauseBtn.textProperty(), "playback.play");
        playPauseBtn.setGraphic(UiHelper.icon(Feather.PLAY, 14, "ml-icon-light"));
    }

    private void reset() {
        pause();
        if (samples.isEmpty()) {
            return;
        }
        currentIndex = 0;
        simTime = samples.getFirst().getTimeSeconds();
        syncScrubberAndDraw();
    }

    private void step(int offset) {
        int nextIndex = currentIndex + offset;
        if (nextIndex < 0 || nextIndex >= samples.size()) {
            return;
        }
        pause();
        currentIndex = nextIndex;
        simTime = samples.get(currentIndex).getTimeSeconds();
        syncScrubberAndDraw();
    }

    private void updateTimeline() {
        stepBackBtn.setDisable(currentIndex == 0);
        stepForwardBtn.setDisable(currentIndex >= samples.size() - 1);
        double startTime = samples.isEmpty() ? 0 : samples.getFirst().getTimeSeconds();
        double elapsed = samples.isEmpty() ? 0 : samples.get(currentIndex).getTimeSeconds() - startTime;
        double duration = samples.isEmpty() ? 0 : samples.getLast().getTimeSeconds() - startTime;
        timeLabel.setText(String.format(Locale.US, "%.2f s / %.2f s", elapsed, duration));
    }

    private double getSpeedMultiplier() {
        String val = speedBox.getValue();
        if (val == null) return 1.0;
        return switch (val) {
            case "0.25x" -> 0.25;
            case "0.5x" -> 0.5;
            case "2x" -> 2.0;
            default -> 1.0;
        };
    }

    private void computeBounds() {
        minX = Double.POSITIVE_INFINITY;
        maxX = Double.NEGATIVE_INFINITY;
        minY = is2D ? 0.0 : -1.0;
        maxY = is2D ? Double.NEGATIVE_INFINITY : 1.0;
        maxSpeed = 1e-6;

        for (RunSample s : samples) {
            minX = Math.min(minX, s.getPositionX());
            maxX = Math.max(maxX, s.getPositionX());
            if (is2D) {
                double y = s.getPositionY() != null ? s.getPositionY() : 0.0;
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            double vy = s.getVelocityY() != null ? s.getVelocityY() : 0.0;
            maxSpeed = Math.max(maxSpeed, Math.hypot(s.getVelocityX(), vy));
        }

        if (Math.abs(maxX - minX) < 1e-6) {
            minX -= 1.0;
            maxX += 1.0;
        }
        if (Math.abs(maxY - minY) < 1e-6) {
            maxY = minY + 1.0;
        }
    }

    private void syncScrubberAndDraw() {
        updatingSlider = true;
        scrubber.setValue(currentIndex);
        updatingSlider = false;
        updateTimeline();
        drawFrame();
    }

    private void resizeCanvases(double width, double height) {
        if (backgroundCanvas.getWidth() == width && backgroundCanvas.getHeight() == height) {
            return;
        }
        for (Canvas layer : layers) {
            layer.setWidth(width);
            layer.setHeight(height);
        }
        redrawLayers();
    }

    private void redrawLayers() {
        double width = backgroundCanvas.getWidth();
        double height = backgroundCanvas.getHeight();
        if (screenX.length != samples.size()) {
            screenX = new double[samples.size()];
            screenY = new double[samples.size()];
        }

        pathCanvas.getGraphicsContext2D().clearRect(0, 0, width, height);
        drawnPathIndex = 0;
        if (width <= 10 || height <= 10) {
            return;
        }

        GraphicsContext gc = backgroundCanvas.getGraphicsContext2D();
        gc.setFill(colors.background());
        gc.fillRect(0, 0, width, height);

        if (samples.isEmpty()) {
            gc.setFill(colors.text());
            gc.setFont(Font.font("Inter", 13));
            gc.fillText(emptyMessage.get(), 24, 36);
        } else {
            double plotW = Math.max(10, width - PAD_LEFT - PAD_RIGHT);
            double plotH = Math.max(10, height - PAD_TOP - PAD_BOTTOM);
            drawBackground(gc, plotW, plotH);
        }
        drawFrame();
    }

    private void drawBackground(GraphicsContext gc, double plotW, double plotH) {
        double spanX = maxX - minX;
        double spanY = maxY - minY;
        double viewMinX = minX;
        double viewMinY = minY;
        if (is2D && equalScaleBtn.isSelected()) {
            double pixelsPerMetre = Math.min(plotW / spanX, plotH / spanY);
            double viewSpanX = plotW / pixelsPerMetre;
            double viewSpanY = plotH / pixelsPerMetre;
            viewMinX -= (viewSpanX - spanX) / 2;
            viewMinY -= (viewSpanY - spanY) / 2;
            spanX = viewSpanX;
            spanY = viewSpanY;
        }

        gc.setStroke(colors.grid());
        gc.setLineWidth(1.0);
        int gridLines = 5;
        for (int i = 0; i <= gridLines; i++) {
            double gx = PAD_LEFT + (plotW * i) / gridLines;
            double gy = PAD_TOP + (plotH * i) / gridLines;
            gc.strokeLine(gx, PAD_TOP, gx, PAD_TOP + plotH);
            gc.strokeLine(PAD_LEFT, gy, PAD_LEFT + plotW, gy);
        }

        gc.setStroke(colors.border());
        gc.setLineWidth(1.2);
        gc.strokeRect(PAD_LEFT, PAD_TOP, plotW, plotH);

        gc.setStroke(colors.path());
        gc.setGlobalAlpha(colors.trailOpacity());
        gc.setLineWidth(1.6);
        gc.beginPath();
        for (int i = 0; i < samples.size(); i++) {
            RunSample sample = samples.get(i);
            double y = is2D && sample.getPositionY() != null ? sample.getPositionY() : 0.0;
            screenX[i] = PAD_LEFT + (sample.getPositionX() - viewMinX) / spanX * plotW;
            screenY[i] = PAD_TOP + plotH - (y - viewMinY) / spanY * plotH;
            if (i == 0) {
                gc.moveTo(screenX[i], screenY[i]);
            } else {
                gc.lineTo(screenX[i], screenY[i]);
            }
        }
        gc.stroke();
        gc.setGlobalAlpha(1.0);

        gc.setFill(colors.text());
        gc.setFont(Font.font("JetBrains Mono", 11));
        gc.fillText(String.format(Locale.US, "x: %.1f m", viewMinX), PAD_LEFT, PAD_TOP + plotH + 18);
        gc.fillText(String.format(Locale.US, "%.1f m", viewMinX + spanX), PAD_LEFT + plotW - 48, PAD_TOP + plotH + 18);
        if (is2D) {
            gc.fillText(String.format(Locale.US, "%.1f m", viewMinY + spanY), 6, PAD_TOP + 10);
            gc.fillText(String.format(Locale.US, "%.1f m", viewMinY), 6, PAD_TOP + plotH);
        }
    }

    private void drawTravelledPath() {
        GraphicsContext gc = pathCanvas.getGraphicsContext2D();
        if (currentIndex < drawnPathIndex) {
            gc.clearRect(0, 0, pathCanvas.getWidth(), pathCanvas.getHeight());
            drawnPathIndex = 0;
        }
        if (currentIndex == drawnPathIndex) {
            return;
        }

        gc.setStroke(colors.path());
        gc.setLineWidth(2.4);
        gc.beginPath();
        gc.moveTo(screenX[drawnPathIndex], screenY[drawnPathIndex]);
        for (int i = drawnPathIndex + 1; i <= currentIndex; i++) {
            gc.lineTo(screenX[i], screenY[i]);
        }
        gc.stroke();
        drawnPathIndex = currentIndex;
    }

    private void drawFrame() {
        double width = motionCanvas.getWidth();
        double height = motionCanvas.getHeight();
        if (width <= 10 || height <= 10) {
            return;
        }

        GraphicsContext gc = motionCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, width, height);
        if (samples.isEmpty()) {
            return;
        }

        drawTravelledPath();
        RunSample cur = samples.get(currentIndex);
        double cx = screenX[currentIndex];
        double cy = screenY[currentIndex];

        double vx = cur.getVelocityX();
        double vy = is2D && cur.getVelocityY() != null ? cur.getVelocityY() : 0.0;
        double vecScale = 52.0 / maxSpeed;
        double tx = cx + vx * vecScale;
        double ty = cy - vy * vecScale;

        gc.setStroke(colors.velocity());
        gc.setLineWidth(2.0);
        gc.strokeLine(cx, cy, tx, ty);

        gc.setFill(colors.body());
        gc.fillOval(cx - 6, cy - 6, 12, 12);
        gc.setStroke(colors.outline());
        gc.setLineWidth(1.5);
        gc.strokeOval(cx - 6, cy - 6, 12, 12);

        double speed = Math.hypot(vx, vy);
        if (is2D) {
            telemetryLabel.setText(String.format(Locale.US,
                    "t = %.2f s  |  x = %.2f m  |  y = %.2f m  |  |v| = %.2f m/s",
                    cur.getTimeSeconds(), cur.getPositionX(),
                    cur.getPositionY() != null ? cur.getPositionY() : 0.0, speed));
        } else {
            telemetryLabel.setText(String.format(Locale.US,
                    "t = %.2f s  |  x = %.2f m  |  v = %.2f m/s",
                    cur.getTimeSeconds(), cur.getPositionX(), vx));
        }
    }

}
