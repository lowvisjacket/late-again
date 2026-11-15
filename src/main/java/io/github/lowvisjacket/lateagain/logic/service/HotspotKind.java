package io.github.lowvisjacket.lateagain.logic.service;

/** The two things the heatmap shows. */
public enum HotspotKind {
    /** A vehicle in service sat still away from a stop. Weight = stalled seconds. */
    STALL,
    /** Two vehicles of the same route and direction ran close together. Weight = detections. */
    BUNCH
}
