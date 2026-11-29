package com.motuslab.ui.experiment;

import com.motuslab.model.Experiment;
import com.motuslab.service.ExperimentMemberService;
import com.motuslab.service.ExperimentService;
import com.motuslab.ui.UiHelper;
import com.motuslab.ui.UiTasks;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

public final class ExperimentActions {
    private final ExperimentService experimentService;
    private final ExperimentMemberService memberService;
    private final Supplier<ExperimentWorkspace> activeWorkspace;
    private final Runnable onCatalogChanged;
    private final Consumer<Experiment> onCreated;
    private final IntConsumer onDeleted;

    public ExperimentActions(ExperimentService experimentService, ExperimentMemberService memberService,
                             Supplier<ExperimentWorkspace> activeWorkspace, Runnable onCatalogChanged,
                             Consumer<Experiment> onCreated, IntConsumer onDeleted) {
        this.experimentService = experimentService;
        this.memberService = memberService;
        this.activeWorkspace = activeWorkspace;
        this.onCatalogChanged = onCatalogChanged;
        this.onCreated = onCreated;
        this.onDeleted = onDeleted;
    }

    public void create() {
        NewExperimentDialog.show(experimentService).ifPresent(created -> {
            onCatalogChanged.run();
            onCreated.accept(created);
        });
    }

    public void edit(Experiment target) {
        if (target != null && EditExperimentDialog.show(target, experimentService)) {
            onCatalogChanged.run();
        }
    }

    public void share(Experiment target) {
        if (target != null) {
            ShareExperimentDialog.show(target, memberService);
        }
    }

    public void setArchived(Experiment target, boolean archive) {
        if (target == null) {
            return;
        }
        ExperimentWorkspace context = activeWorkspace.get();
        UiTasks.run(() -> {
            experimentService.setExperimentArchived(target.getId(), archive);
            return null;
        }, ignored -> onCatalogChanged.run(), error -> {
            if (context == activeWorkspace.get()) {
                UiHelper.showError("ui.operationFailed", () -> UiTasks.errorMessage(error));
            }
        });
    }

    public void delete(Experiment target) {
        if (target == null) {
            return;
        }
        boolean confirmed = UiHelper.showConfirm(
                "ui.deleteExperiment", target::getTitle, "experiment.deleteConfirmation"
        );
        if (confirmed) {
            int experimentId = target.getId();
            ExperimentWorkspace context = activeWorkspace.get();
            UiTasks.run(() -> {
                experimentService.deleteExperiment(experimentId);
                return null;
            }, ignored -> {
                onDeleted.accept(experimentId);
                onCatalogChanged.run();
            }, error -> {
                if (context == activeWorkspace.get()) {
                    UiHelper.showError("ui.couldNotDeleteTheExperiment", () -> UiTasks.errorMessage(error));
                }
            });
        }
    }
}
