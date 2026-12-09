package io.genui.agent.run;

public enum RunStatus {
    RUNNING,
    AWAITING_ACTION,
    COMPLETED,
    CANCELLED,
    FAILED;

    public boolean terminal() {
        return this == COMPLETED || this == CANCELLED || this == FAILED;
    }
}
