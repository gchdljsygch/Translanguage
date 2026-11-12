package com.pingsu.transpiler.internal.emit;
import com.pingsu.transpiler.*;
import com.pingsu.transpiler.internal.source.CompilationArtifact;
/** One backend execution result with its exact provenance and last valid stage. */
public final class Emission {
    public final TranspileResult result;
    public final CompilationArtifact artifact;
    public final DebugArtifact debug;
    public Emission(TranspileResult result,CompilationArtifact artifact,DebugArtifact debug){this.result=result;this.artifact=artifact;this.debug=debug;}
}
