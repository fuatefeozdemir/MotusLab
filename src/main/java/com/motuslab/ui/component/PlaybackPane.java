package com.motuslab.ui.component;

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
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import org.kordamp.ikonli.feather.Feather;

import java.util.List;
import java.util.Locale;

public class PlaybackPane extends BorderPane {

    private final Pane canvasHolder = new Pane();
    private final Canvas canvas = new Canvas();

    private final Label titleLabel = new Label("Canlı Hareket Sahnesi");
    private final Label telemetryLabel = new Label("Bir çalıştırma seçin.");

    private final Button playPauseBtn = new Button("Oynat", UiHelper.icon(Feather.PLAY, 14, "ml-icon-light"));
    private final Button resetBtn = new Button("", UiHelper.icon(Feather.ROTATE_CCW, 14));
    private final Slider scrubber = new Slider(0, 1, 0);
    private final ComboBox<String> speedBox = new ComboBox<>(
            FXCollections.observableArrayList("0.25x", "0.5x", "1x", "2x")
    );

    private List<RunSample> samples = List.of();
    private boolean is2D = false;
    private double minX, maxX, minY, maxY;
    private double maxSpeed = 1.0;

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
            syncScrubberAndDraw();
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
        canvasHolder.getChildren().add(canvas);
        canvas.widthProperty().bind(canvasHolder.widthProperty());
        canvas.heightProperty().bind(canvasHolder.heightProperty());
        canvas.widthProperty().addListener((obs, o, n) -> drawFrame());
        canvas.heightProperty().addListener((obs, o, n) -> drawFrame());
        setCenter(canvasHolder);

        // --- Alt Kontrol Çubuğu ---
        playPauseBtn.getStyleClass().add("ml-btn-primary");
        playPauseBtn.setGraphicTextGap(6);
        playPauseBtn.setDisable(true);
        playPauseBtn.setOnAction(e -> togglePlay());

        resetBtn.getStyleClass().add("ml-btn-secondary");
        resetBtn.setTooltip(new Tooltip("Başa Sar"));
        resetBtn.setDisable(true);
        resetBtn.setOnAction(e -> reset());

        scrubber.setDisable(true);
        HBox.setHgrow(scrubber, Priority.ALWAYS);
        scrubber.valueProperty().addListener((obs, o, n) -> {
            if (updatingSlider || samples.isEmpty()) {
                return;
            }
            currentIndex = Math.max(0, Math.min(samples.size() - 1, (int) Math.round(n.doubleValue())));
            simTime = samples.get(currentIndex).getTimeSeconds();
            drawFrame();
        });

        speedBox.getSelectionModel().select("1x");
        speedBox.setPrefWidth(82);

        HBox controls = new HBox(10, playPauseBtn, resetBtn, scrubber, speedBox);
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.getStyleClass().add("ml-card");

        VBox bottomWrap = new VBox(controls);
        bottomWrap.setPadding(new Insets(12, 0, 0, 0));
        setBottom(bottomWrap);
    }

    public void load(Experiment experiment, SimulationRun run, List<RunSample> runSamples) {
        stop();
        this.samples = runSamples != null ? runSamples : List.of();
        this.currentIndex = 0;
        this.simTime = 0.0;

        if (experiment == null || run == null || samples.isEmpty()) {
            titleLabel.setText("Canlı Hareket Sahnesi");
            telemetryLabel.setText("Tamamlanmış bir çalıştırma seçin.");
            playPauseBtn.setDisable(true);
            resetBtn.setDisable(true);
            scrubber.setDisable(true);
            drawFrame();
            return;
        }

        this.is2D = "PROJECTILE_2D".equals(experiment.getSimulationTypeCode())
                || samples.getFirst().getPositionY() != null;

        titleLabel.setText(experiment.getTitle() + " — " + run.getDisplayName());
        computeBounds();

        playPauseBtn.setDisable(samples.size() < 2);
        resetBtn.setDisable(samples.size() < 2);
        scrubber.setDisable(samples.size() < 2);
        scrubber.setMin(0);
        scrubber.setMax(Math.max(1, samples.size() - 1));

        syncScrubberAndDraw();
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
            }
            playing = true;
            lastFrameNs = 0L;
            playPauseBtn.setText("Duraklat");
            playPauseBtn.setGraphic(UiHelper.icon(Feather.PAUSE, 14, "ml-icon-light"));
            timer.start();
        }
    }

    private void pause() {
        playing = false;
        lastFrameNs = 0L;
        timer.stop();
        playPauseBtn.setText("Oynat");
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
            if (is2D && s.getPositionY() != null) {
                minY = Math.min(minY, s.getPositionY());
                maxY = Math.max(maxY, s.getPositionY());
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
        drawFrame();
    }

    private void drawFrame() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 10 || h <= 10) {
            return;
        }

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.setFill(Color.web("#FCFBF9"));
        gc.fillRect(0, 0, w, h);

        if (samples.isEmpty()) {
            gc.setFill(Color.web("#99929A"));
            gc.setFont(Font.font("Inter", 13));
            gc.fillText("Oynatmak için tamamlanmış bir çalıştırma seçin.", 24, 36);
            return;
        }

        double padL = 56, padR = 32, padT = 28, padB = 42;
        double plotW = Math.max(10, w - padL - padR);
        double plotH = Math.max(10, h - padT - padB);

        // --- Grid ---
        gc.setStroke(Color.rgb(32, 45, 62, 0.08));
        gc.setLineWidth(1.0);
        int gridLines = 5;
        for (int i = 0; i <= gridLines; i++) {
            double gx = padL + (plotW * i) / gridLines;
            double gy = padT + (plotH * i) / gridLines;
            gc.strokeLine(gx, padT, gx, padT + plotH);
            gc.strokeLine(padL, gy, padL + plotW, gy);
        }

        // --- Eksenler ---
        gc.setStroke(Color.web("#DDD5D1"));
        gc.setLineWidth(1.2);
        gc.strokeRect(padL, padT, plotW, plotH);

        // --- Tam Yörünge (Soluk) ---
        gc.setStroke(Color.rgb(215, 16, 97, 0.22));
        gc.setLineWidth(1.6);
        gc.beginPath();
        for (int i = 0; i < samples.size(); i++) {
            RunSample s = samples.get(i);
            double px = mapX(s.getPositionX(), padL, plotW);
            double py = mapY(is2D && s.getPositionY() != null ? s.getPositionY() : 0.0, padT, plotH);
            if (i == 0) gc.moveTo(px, py);
            else gc.lineTo(px, py);
        }
        gc.stroke();

        // --- Kat Edilen Yol ---
        gc.setStroke(Color.web("#D71061"));
        gc.setLineWidth(2.4);
        gc.beginPath();
        for (int i = 0; i <= currentIndex; i++) {
            RunSample s = samples.get(i);
            double px = mapX(s.getPositionX(), padL, plotW);
            double py = mapY(is2D && s.getPositionY() != null ? s.getPositionY() : 0.0, padT, plotH);
            if (i == 0) gc.moveTo(px, py);
            else gc.lineTo(px, py);
        }
        gc.stroke();

        // --- Aktif Cisim ve Hız Vektörü ---
        RunSample cur = samples.get(currentIndex);
        double cx = mapX(cur.getPositionX(), padL, plotW);
        double cy = mapY(is2D && cur.getPositionY() != null ? cur.getPositionY() : 0.0, padT, plotH);

        double vx = cur.getVelocityX();
        double vy = is2D && cur.getVelocityY() != null ? cur.getVelocityY() : 0.0;
        double vecScale = 52.0 / maxSpeed;
        double tx = cx + vx * vecScale;
        double ty = cy - vy * vecScale;

        gc.setStroke(Color.web("#547D9C"));
        gc.setLineWidth(2.0);
        gc.strokeLine(cx, cy, tx, ty);

        gc.setFill(Color.web("#7D0140"));
        gc.fillOval(cx - 6, cy - 6, 12, 12);
        gc.setStroke(Color.WHITE);
        gc.setLineWidth(1.5);
        gc.strokeOval(cx - 6, cy - 6, 12, 12);

        // --- Eksen Etiketleri ---
        gc.setFill(Color.web("#706A75"));
        gc.setFont(Font.font("JetBrains Mono", 11));
        gc.fillText(String.format(Locale.US, "x: %.1f m", minX), padL, padT + plotH + 18);
        gc.fillText(String.format(Locale.US, "%.1f m", maxX), padL + plotW - 48, padT + plotH + 18);
        if (is2D) {
            gc.fillText(String.format(Locale.US, "%.1f m", maxY), 6, padT + 10);
            gc.fillText(String.format(Locale.US, "%.1f m", minY), 6, padT + plotH);
        }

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

    private double mapX(double x, double padL, double plotW) {
        return padL + ((x - minX) / (maxX - minX)) * plotW;
    }

    private double mapY(double y, double padT, double plotH) {
        return padT + plotH - ((y - minY) / (maxY - minY)) * plotH;
    }
}