package com.pingsu.transpiler.internal.parser;

import java.util.HashSet;
import java.util.Set;

/** Context-sensitive grammar state, shared only by modules in a single parse session. */
final class GrammarContext {
    final boolean moduleCode;
    boolean strict, module, async, generator, ambientContext, allowIn = true;
    int functionDepth, loops, switches, namespaceBodyDepth;
    final Set<String> labels = new HashSet<>();
    final Set<String> iterationLabels = new HashSet<>();

    GrammarContext copy(){GrammarContext copy=new GrammarContext(moduleCode);copy.restore(this);return copy;}
    void restore(GrammarContext other){
        strict=other.strict;module=other.module;async=other.async;generator=other.generator;ambientContext=other.ambientContext;allowIn=other.allowIn;
        functionDepth=other.functionDepth;loops=other.loops;switches=other.switches;namespaceBodyDepth=other.namespaceBodyDepth;
        labels.clear();labels.addAll(other.labels);iterationLabels.clear();iterationLabels.addAll(other.iterationLabels);
    }
    GrammarContext(boolean moduleCode) {
        this.moduleCode = moduleCode;
        this.strict = moduleCode;
    }
}
