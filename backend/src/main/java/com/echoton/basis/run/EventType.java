package com.echoton.basis.run;

/** Type of a run event, see GLOSSARY "Lauf-Ereignis". The wire value is the {@code type} of the interface format. */
public enum EventType {
    START("start", true),
    STEP("step", true),
    LOG("log", true),
    RESULT("result", true),
    END("end", true),
    UNDO_RESULT("undo-result", true),
    STATUS("status", false),
    UNDO("undo", false);

    private final String value;
    private final boolean reportedByRuntime;

    EventType(String value, boolean reportedByRuntime) {
        this.value = value;
        this.reportedByRuntime = reportedByRuntime;
    }

    public String value() {
        return value;
    }

    /** Whether the runtime may report this type; the others are written by the backend itself. */
    public boolean reportedByRuntime() {
        return reportedByRuntime;
    }

    public static EventType from(String value) {
        for (EventType t : values()) {
            if (t.value.equals(value)) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unknown event type: " + value);
    }
}
