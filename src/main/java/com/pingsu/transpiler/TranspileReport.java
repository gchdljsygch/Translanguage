package com.pingsu.transpiler;

import java.util.*;

/** Detailed result without altering TranspileResult's error/empty-output contract. */
public final class TranspileReport {
    private final String sourceMap;
    private final boolean sourceMapComplete;
    private final TranspileResult result;
    private final OutputKind outputKind;
    private final TranspileOptions effectiveOptions;
    private final List<RuntimeRequirement> runtimeRequirements;
    private final List<String> notices;
    private final DebugArtifact debugArtifact;
    public TranspileReport(TranspileResult result, OutputKind outputKind, TranspileOptions options,
            List<RuntimeRequirement> requirements, List<String> notices, DebugArtifact debugArtifact, String sourceMap, boolean sourceMapComplete) {
        this.sourceMap=sourceMap; this.sourceMapComplete=sourceMapComplete;
        this.result=Objects.requireNonNull(result); this.outputKind=Objects.requireNonNull(outputKind);
        this.effectiveOptions=Objects.requireNonNull(options);
        this.runtimeRequirements=Collections.unmodifiableList(new ArrayList<>(requirements));
        this.notices=Collections.unmodifiableList(new ArrayList<>(notices)); this.debugArtifact=debugArtifact;
    }
    public Optional<String> sourceMap() { return Optional.ofNullable(sourceMap); }
    public boolean sourceMapComplete() { return sourceMapComplete; }
    public TranspileResult result() { return result; }
    public OutputKind outputKind() { return outputKind; }
    public TranspileOptions effectiveOptions() { return effectiveOptions; }
    public List<RuntimeRequirement> runtimeRequirements() { return runtimeRequirements; }
    public List<String> notices() { return notices; }
    public Optional<DebugArtifact> debugArtifact() { return Optional.ofNullable(debugArtifact); }
}
