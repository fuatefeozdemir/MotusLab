package com.motuslab.service;

import com.motuslab.exception.AuthorizationException;
import com.motuslab.model.User;

import java.util.concurrent.Callable;

public final class SessionManager {

    private static volatile User currentUser;
    private static final ScopedValue<User> TASK_USER = ScopedValue.newInstance();

    private SessionManager() {
    }

    public static void setCurrentUser(User user) {
        currentUser = user;
    }

    public static User getCurrentUser() {
        return TASK_USER.isBound() ? TASK_USER.get() : currentUser;
    }

    public static <T> T withUser(User user, Callable<T> work) throws Exception {
        return ScopedValue.where(TASK_USER, user).call(work::call);
    }

    public static User requireCurrentUser() {
        User user = getCurrentUser();
        if (user == null) {
            throw new AuthorizationException("Bu işlem için giriş yapmanız gerekiyor.");
        }
        return user;
    }

    public static boolean isLoggedIn() {
        return getCurrentUser() != null;
    }

    public static void clear() {
        currentUser = null;
    }
}
