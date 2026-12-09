package io.genui.core.contract;

/**
 * Raised when an agent-produced component or action violates its contract.
 * The code is stable and safe to expose to the frontend.
 */
public final class UiContractException extends RuntimeException {

    private final String code;

    public UiContractException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
