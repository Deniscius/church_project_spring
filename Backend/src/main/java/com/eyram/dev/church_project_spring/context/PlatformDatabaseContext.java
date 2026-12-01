package com.eyram.dev.church_project_spring.context;

import java.util.function.Supplier;

public final class PlatformDatabaseContext {
    private static final ThreadLocal<Boolean> ALLOWED = new ThreadLocal<>();
    private PlatformDatabaseContext() {}
    public static boolean isAllowed() { return Boolean.TRUE.equals(ALLOWED.get()); }
    public static <T> T run(Supplier<T> action) {
        Boolean before = ALLOWED.get();
        ALLOWED.set(true);
        try { return action.get(); }
        finally { if (before == null) ALLOWED.remove(); else ALLOWED.set(before); }
    }
}
