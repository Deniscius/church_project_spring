package com.eyram.dev.church_project_spring.monitoring.internal;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Transforme en incident chaque erreur déjà journalisée, y compris celles que les tâches planifiées
 * interceptent. Le code métier n'a donc rien à appeler. Seul le modèle du message est conservé
 * (« Échec du balayage {} »), jamais ses valeurs.
 */
@Component
class IncidentAppender extends AppenderBase<ILoggingEvent> {
    private static final String ROOT = "com.eyram.dev.church_project_spring.";
    private static final String[] WATCHED_WARNINGS = {
        ROOT + "business.service.payment.", ROOT + "business.service.billing.",
        ROOT + "business.service.accounting.", ROOT + "business.utils.exception.", ROOT + "notifications."
    };
    private static final int MAX_APP_FRAMES = 8;
    private final IncidentBuffer buffer;

    IncidentAppender(IncidentBuffer buffer) { this.buffer = buffer; }

    @PostConstruct void attach() {
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) return;
        setContext(context);
        setName("technical-incidents-" + UUID.randomUUID());
        start();
        context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(this);
    }

    @PreDestroy void detach() {
        if (getContext() instanceof LoggerContext context) {
            context.getLogger(Logger.ROOT_LOGGER_NAME).detachAppender(this);
        }
        stop();
    }

    @Override protected void append(ILoggingEvent event) {
        if (!relevant(event)) return;
        IThrowableProxy error = event.getThrowableProxy();
        IThrowableProxy cause = error;
        for (int depth = 0; cause != null && cause.getCause() != null && depth < 10; depth++) cause = cause.getCause();

        String logger = event.getLoggerName();
        String component = logger.substring(logger.lastIndexOf('.') + 1);
        var mdc = event.getMDCPropertyMap();
        String route = mdc.get("route");
        boolean request = mdc.get("requestId") != null;
        boolean task = !request && event.getThreadName() != null
                && event.getThreadName().matches("(app-scheduled|saspay-reconcile|mail-outbox|parish-events|mail|pdf)-.*");
        String topFrame = appFrame(error);

        buffer.add(new Incident(
                task ? Incident.TASK : Incident.SERVER,
                event.getLevel().isGreaterOrEqual(Level.ERROR) ? "ERREUR" : "AVERTISSEMENT",
                title(event, component),
                route != null ? route : topFrame != null ? topFrame.replaceAll("\\(.*", "") : component,
                component,
                cause == null ? null : cause.getClassName(),
                cause == null ? null : Redactor.clean(cause.getMessage(), 500),
                stack(error), topFrame, Instant.ofEpochMilli(event.getTimeStamp()), uuid(mdc.get("requestId"))));
    }

    private static boolean relevant(ILoggingEvent event) {
        String logger = event.getLoggerName();
        if (logger.startsWith(ROOT + "monitoring.")) return false;
        boolean ours = logger.startsWith(ROOT);
        if (event.getLevel().isGreaterOrEqual(Level.ERROR)) return ours || event.getThrowableProxy() != null;
        if (event.getLevel() != Level.WARN || !ours) return false;
        for (String prefix : WATCHED_WARNINGS) if (logger.startsWith(prefix)) return true;
        return false;
    }

    /** Un message de bibliothèque peut contenir des valeurs déjà concaténées : il est donc masqué. */
    private static String title(ILoggingEvent event, String component) {
        String template = event.getMessage() == null ? "" : event.getMessage();
        if (template.startsWith("Unhandled exception")) return plainCause(event.getThrowableProxy());
        template = template.replaceAll("\\s*\\[(traceId|requestId)=\\{}]", "").replace("{}", "…");
        String cleaned = event.getLoggerName().startsWith(ROOT) ? template : Redactor.clean(template, 250);
        return cleaned == null || cleaned.isBlank() ? "Erreur dans " + component : cleaned;
    }

    /** Nomme en clair les pannes que leur exception décrit mal (« Broken pipe » : la base ne répond plus). */
    private static String plainCause(IThrowableProxy error) {
        IThrowableProxy current = error;
        for (int depth = 0; current != null && depth < 10; depth++, current = current.getCause()) {
            String type = current.getClassName();
            if (type.endsWith(".JDBCConnectionException") || type.endsWith(".CannotGetJdbcConnectionException")
                    || type.endsWith(".SQLTransientConnectionException") || type.endsWith(".CannotCreateTransactionException")) {
                return "Base de données injoignable pendant une requête";
            }
            if (type.equals("java.lang.OutOfMemoryError")) return "Mémoire du serveur épuisée";
        }
        return "Erreur inattendue pendant une requête";
    }

    private static String appFrame(IThrowableProxy error) {
        String found = null;
        IThrowableProxy current = error;
        for (int depth = 0; current != null && depth < 10; depth++, current = current.getCause()) {
            for (var frame : current.getStackTraceElementProxyArray()) {
                if (isOurs(frame.getStackTraceElement())) { found = shortFrame(frame.getStackTraceElement()); break; }
            }
        }
        return found;
    }

    private static String stack(IThrowableProxy error) {
        if (error == null) return null;
        StringBuilder text = new StringBuilder();
        IThrowableProxy current = error;
        for (int depth = 0; current != null && depth < 5; depth++, current = current.getCause()) {
            if (depth > 0) text.append("Cause : ");
            String message = Redactor.clean(current.getMessage(), 300);
            text.append(current.getClassName()).append(message == null ? "" : " : " + message).append('\n');
            int index = 0, ours = 0;
            for (var frame : current.getStackTraceElementProxyArray()) {
                boolean own = isOurs(frame.getStackTraceElement());
                if (index++ < 2 || own && ours < MAX_APP_FRAMES) {
                    if (own) ours++;
                    text.append("  à ").append(shortFrame(frame.getStackTraceElement())).append('\n');
                }
            }
        }
        return text.toString();
    }

    private static boolean isOurs(StackTraceElement frame) {
        return frame.getClassName().startsWith(ROOT) && !frame.getClassName().contains("$$")
                && !frame.getClassName().endsWith("PlatformDatabaseScopeAspect")
                && !frame.getClassName().endsWith("TenantJpaDialect")
                && !frame.getClassName().contains(".shared.")
                && !(frame.getClassName().contains(".security.") && frame.getClassName().endsWith("Filter"));
    }

    private static String shortFrame(StackTraceElement frame) {
        String name = frame.getClassName();
        return name.substring(name.lastIndexOf('.') + 1) + "." + frame.getMethodName()
                + "(" + (frame.getFileName() == null ? "?" : frame.getFileName()) + ":" + frame.getLineNumber() + ")";
    }

    private static UUID uuid(String value) {
        try { return value == null ? null : UUID.fromString(value); }
        catch (IllegalArgumentException invalid) { return null; }
    }
}
