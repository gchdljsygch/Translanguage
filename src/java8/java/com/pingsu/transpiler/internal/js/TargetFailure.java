package com.pingsu.transpiler.internal.js;

import com.pingsu.transpiler.internal.compat.Compat;
import com.pingsu.transpiler.Diagnostic;
import java.util.List;

/** Expected target rejection, with no partially emitted artifact. */
public final class TargetFailure extends RuntimeException {
    private final List<Diagnostic> diagnostics;
    private final String source;
    public String source() { return source; }
    public TargetFailure(List<Diagnostic> diagnostics) { this(diagnostics,null); }
    public TargetFailure(List<Diagnostic> diagnostics,String source) { super(null, null, false, false); this.source=source; this.diagnostics = Compat.copyList(diagnostics); }
    public List<Diagnostic> diagnostics() { return diagnostics; }
}
