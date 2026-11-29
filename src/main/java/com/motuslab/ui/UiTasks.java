package com.motuslab.ui;

import com.motuslab.model.User;
import com.motuslab.service.SessionManager;
import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static com.motuslab.ui.I18n.tr;

public final class UiTasks {

    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(4,
            Thread.ofPlatform().daemon().name("motuslab-worker-", 1).factory());

    private UiTasks() {
    }

    public static <T> Task<T> run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        User user = SessionManager.getCurrentUser();
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                if (SessionManager.getCurrentUser() != user) {
                    throw new CancellationException();
                }
                return SessionManager.withUser(user, work);
            }
        };
        task.setOnSucceeded(event -> {
            if (SessionManager.getCurrentUser() == user) {
                onSuccess.accept(task.getValue());
            }
        });
        task.setOnFailed(event -> {
            Throwable error = task.getException();
            if (SessionManager.getCurrentUser() == user && !(error instanceof CancellationException)) {
                onFailure.accept(error);
            }
        });
        WORKERS.execute(task);
        return task;
    }

    public static String translateError(String source) {
        return I18n.errorText(source);
    }

    public static String errorMessage(Throwable error) {
        return error.getMessage() == null ? tr("error.operation") : translateError(error.getMessage());
    }
}
