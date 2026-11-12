package com.pingsu.transpiler;

import java.util.Objects;

/** Immutable, reusable output configuration. Merge order: defaults, preset, explicit values. */
public final class TranspileOptions {
    private final JavaScriptTarget target;
    private final DecoratorMode decorators;
    private final MediaType mediaType;
    private final ModuleKind module;
    private final LoopInitializerMode loopInitializer;
    private final FunctionNameMode functionNames;
    private final BigIntMode bigInt;
    private final LexicalMode lexicalMode;
    private final CommentMode comments;
    private final OutputFormat format;
    private final DebugArtifactMode debugArtifact;
    private final DiagnosticMode diagnostics;
    private final SourceMapMode sourceMap;
    private final String sourceMapFile, sourceMappingUrl;
    private final java.util.Set<String> runtimeCapabilities;
    private final JsxOptions jsx;
    private final int maxDiagnostics;
    private final OutputPreset preset;
    private TranspileOptions(Builder b) {
        preset = b.preset;
        sourceMap=b.sourceMap; sourceMapFile=b.sourceMapFile; sourceMappingUrl=b.sourceMappingUrl;
        runtimeCapabilities=b.runtimeCapabilities==null?null:java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(b.runtimeCapabilities));
        if(sourceMappingUrl!=null&&(sourceMappingUrl.indexOf('\n')>=0||sourceMappingUrl.indexOf('\r')>=0||sourceMappingUrl.indexOf('\u2028')>=0||sourceMappingUrl.indexOf('\u2029')>=0))throw new IllegalArgumentException("sourceMappingUrl must be a single line");
        target = b.target != null ? b.target : (b.preset != null ? JavaScriptTarget.ES5 : JavaScriptTarget.PRESERVE);
        decorators = b.decorators != null ? b.decorators : DecoratorMode.STANDARD;
        mediaType = b.mediaType != null ? b.mediaType : MediaType.AUTO;
        module = b.module != null ? b.module : ModuleKind.PRESERVE;
        loopInitializer = b.loopInitializer != null ? b.loopInitializer : (b.preset != null ? LoopInitializerMode.HOIST_DECLARATIONS : LoopInitializerMode.INLINE);
        functionNames = b.functionNames != null ? b.functionNames : (b.preset != null ? FunctionNameMode.BEST_EFFORT : FunctionNameMode.STRICT);
        bigInt = b.bigInt != null ? b.bigInt : (b.preset != null ? BigIntMode.REJECT : BigIntMode.ASSUME_NATIVE);
        lexicalMode = b.lexicalMode != null ? b.lexicalMode : LexicalMode.STRICT;
        comments = b.comments != null ? b.comments : CommentMode.ALL;
        format = b.format != null ? b.format : OutputFormat.AUTO;
        debugArtifact = b.debugArtifact != null ? b.debugArtifact : DebugArtifactMode.NONE;
        diagnostics = b.diagnostics != null ? b.diagnostics : DiagnosticMode.FIRST_ERROR;
        jsx = b.jsx == null ? JsxOptions.classic() : b.jsx;
        maxDiagnostics = b.maxDiagnostics;
        if (jsx.mode() == JsxMode.PRESERVE && module == ModuleKind.COMMONJS)throw new IllegalArgumentException("COMMONJS with JSX PRESERVE requires a JSX-aware module backend");
        if (jsx.mode() == JsxMode.PRESERVE && target != JavaScriptTarget.PRESERVE)
            throw new IllegalArgumentException("JSX PRESERVE requires target PRESERVE");
        if (maxDiagnostics < 1 || maxDiagnostics > 1000) throw new IllegalArgumentException("maxDiagnostics must be 1..1000");
    }
    public static Builder builder() { return new Builder(); }
    public Builder toBuilder() { return new Builder(this); }
    public JavaScriptTarget target() { return target; }
    public DecoratorMode decorators() { return decorators; }
    public MediaType mediaType() { return mediaType; }
    public ModuleKind module() { return module; }
    public LoopInitializerMode loopInitializer() { return loopInitializer; }
    public FunctionNameMode functionNames() { return functionNames; }
    public BigIntMode bigInt() { return bigInt; }
    public LexicalMode lexicalMode() { return lexicalMode; }
    public CommentMode comments() { return comments; }
    public OutputFormat format() { return format; }
    public DebugArtifactMode debugArtifact() { return debugArtifact; }
    public DiagnosticMode diagnostics() { return diagnostics; }
    public SourceMapMode sourceMap() { return sourceMap; }
    public String sourceMapFile() { return sourceMapFile; }
    public String sourceMappingUrl() { return sourceMappingUrl; }
    /** Empty Optional means no host capabilities were declared, not that they were detected. */
    public java.util.Optional<java.util.Set<String>> runtimeCapabilities() { return java.util.Optional.ofNullable(runtimeCapabilities); }
    public JsxOptions jsx() { return jsx; }
    public int maxDiagnostics() { return maxDiagnostics; }
    public OutputPreset preset() { return preset; }
    public static final class Builder {
        private SourceMapMode sourceMap=SourceMapMode.NONE;
        private String sourceMapFile, sourceMappingUrl;
        private java.util.Set<String> runtimeCapabilities;
        private OutputPreset preset;
        private JsxOptions jsx;
        private int maxDiagnostics = 20;
        private JavaScriptTarget target;
        private DecoratorMode decorators;
        private MediaType mediaType;
        private ModuleKind module;
        private LoopInitializerMode loopInitializer;
        private FunctionNameMode functionNames;
        private BigIntMode bigInt;
        private LexicalMode lexicalMode;
        private CommentMode comments;
        private OutputFormat format;
        private DebugArtifactMode debugArtifact;
        private DiagnosticMode diagnostics;
        private Builder() {}
        private Builder(TranspileOptions o) {
            preset=o.preset; jsx=o.jsx; maxDiagnostics=o.maxDiagnostics;
            sourceMap=o.sourceMap; sourceMapFile=o.sourceMapFile; sourceMappingUrl=o.sourceMappingUrl; runtimeCapabilities=o.runtimeCapabilities;
            target=o.target;
            decorators=o.decorators;
            mediaType=o.mediaType;
            module=o.module;
            loopInitializer=o.loopInitializer;
            functionNames=o.functionNames;
            bigInt=o.bigInt;
            lexicalMode=o.lexicalMode;
            comments=o.comments;
            format=o.format;
            debugArtifact=o.debugArtifact;
            diagnostics=o.diagnostics;
        }
        public Builder target(JavaScriptTarget value) { target=Objects.requireNonNull(value); return this; }
        public Builder decorators(DecoratorMode value) { decorators=Objects.requireNonNull(value); return this; }
        public Builder mediaType(MediaType value) { mediaType=Objects.requireNonNull(value); return this; }
        public Builder module(ModuleKind value) { module=Objects.requireNonNull(value); return this; }
        public Builder loopInitializer(LoopInitializerMode value) { loopInitializer=Objects.requireNonNull(value); return this; }
        public Builder functionNames(FunctionNameMode value) { functionNames=Objects.requireNonNull(value); return this; }
        public Builder bigInt(BigIntMode value) { bigInt=Objects.requireNonNull(value); return this; }
        public Builder lexicalMode(LexicalMode value) { lexicalMode=Objects.requireNonNull(value); return this; }
        public Builder comments(CommentMode value) { comments=Objects.requireNonNull(value); return this; }
        public Builder format(OutputFormat value) { format=Objects.requireNonNull(value); return this; }
        public Builder debugArtifact(DebugArtifactMode value) { debugArtifact=Objects.requireNonNull(value); return this; }
        public Builder diagnostics(DiagnosticMode value) { diagnostics=Objects.requireNonNull(value); return this; }
        public Builder sourceMap(SourceMapMode value) { sourceMap=Objects.requireNonNull(value); return this; }
        public Builder sourceMapFile(String value) { sourceMapFile=Objects.requireNonNull(value); return this; }
        public Builder sourceMappingUrl(String value) { sourceMappingUrl=Objects.requireNonNull(value); return this; }
        public Builder runtimeCapabilities(java.util.Set<String> value) { runtimeCapabilities=new java.util.LinkedHashSet<>(Objects.requireNonNull(value)); for(String capability:runtimeCapabilities)Objects.requireNonNull(capability); return this; }
        public Builder jsx(JsxOptions value) { jsx=Objects.requireNonNull(value); return this; }
        public Builder preset(OutputPreset value) { preset=Objects.requireNonNull(value); return this; }
        public Builder maxDiagnostics(int value) { maxDiagnostics=value; return this; }
        public TranspileOptions build() { return new TranspileOptions(this); }
    }
}
