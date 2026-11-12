package com.pingsu.transpiler;

import java.util.Objects;

/** A recognized syntax or compiler-generated host dependency, not whole-program analysis. */
public final class RuntimeRequirement {
    private final String capability;
    private final boolean fallback;
    public RuntimeRequirement(String capability, boolean fallback) { this.capability=Objects.requireNonNull(capability); this.fallback=fallback; }
    public String capability() { return capability; }
    public boolean hasFallback() { return fallback; }
    @Override public boolean equals(Object o) { return o instanceof RuntimeRequirement && capability.equals(((RuntimeRequirement)o).capability) && fallback==((RuntimeRequirement)o).fallback; }
    @Override public int hashCode() { return Objects.hash(capability, fallback); }
}
