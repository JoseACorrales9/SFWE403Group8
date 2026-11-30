package edu.arizona.gdas;

import java.util.Map;

/** The existing application vocabulary, shared by status writes and applicant views. */
public final class ApplicationTerminology {
    private ApplicationTerminology() {}

    public static final Map<String, String> STATES = Map.of(
        "IN_PROCESS", "In process", "SUBMITTED", "Submitted", "IN_REVIEW", "In review");
    public static final Map<String, String> DECISIONS = Map.of(
        "UNDECIDED", "Undecided", "ADMIT", "Admitted", "DENY", "Denied", "DEFER", "Deferred");

    public static String stateLabel(String code) { return STATES.getOrDefault(code, "Status unavailable"); }
    public static String decisionLabel(String code) { return DECISIONS.getOrDefault(code, "Decision unavailable"); }
}

