package com.pingsu.transpiler.internal.emit;
import com.pingsu.transpiler.TranspileOptions;
import com.pingsu.transpiler.internal.source.CompilationArtifact;
import java.util.Objects;
/** Internal adapter preserving JavaScriptEmitter's three-argument functional method. */
public final class EmitRequest {
    public final String sourceName,original;
    public final CompilationArtifact artifact;
    public final TranspileOptions options;
    public EmitRequest(String sourceName,String original,CompilationArtifact artifact,TranspileOptions options){
        this.sourceName=Objects.requireNonNull(sourceName);this.original=Objects.requireNonNull(original);this.artifact=Objects.requireNonNull(artifact);this.options=Objects.requireNonNull(options);
    }
}
