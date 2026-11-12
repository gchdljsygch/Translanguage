package com.pingsu.transpiler;

import com.pingsu.transpiler.internal.parser.*;
import com.pingsu.transpiler.internal.emit.OutputText;
import com.pingsu.transpiler.internal.js.TargetFailure;
import com.pingsu.transpiler.syntax.*;
import java.util.*;

/** Reusable TypeScript compilation service. All mutable state belongs to one session. */
public final class TypeScriptTranspiler implements Transpiler {
    private final List<TransformationPass> passes;
    private final TranspileOptions options;
    private final JavaScriptEmitter emitter;
    private final boolean builtInPipeline;
    public TypeScriptTranspiler() { this(JavaScriptTarget.PRESERVE); }
    public TypeScriptTranspiler(JavaScriptTarget target) { this(target, DecoratorMode.STANDARD); }
    public TypeScriptTranspiler(JavaScriptTarget target, DecoratorMode decorators) {
        this(TranspileOptions.builder().target(target).decorators(decorators).build());
    }
    public TypeScriptTranspiler(TranspileOptions options) {
        this.options=Objects.requireNonNull(options);this.builtInPipeline=true;
        List<TransformationPass> defaults=new ArrayList<>();
        if(options.jsx().mode()==JsxMode.CLASSIC) defaults.add(new JsxLoweringPass(options.jsx().factory(),options.jsx().fragment()));
        defaults.add(new TypeErasurePass()); defaults.add(new EnumLoweringPass()); defaults.add(new NamespaceLoweringPass());
        defaults.add(new AutoAccessorLoweringPass()); defaults.add(new DecoratorLoweringPass(options.decorators()));
        this.passes=Collections.unmodifiableList(defaults); this.emitter=new DefaultJavaScriptEmitter();
    }
    public TypeScriptTranspiler(List<TransformationPass> passes) { this(JavaScriptTarget.PRESERVE, passes); }
    public TypeScriptTranspiler(JavaScriptTarget target, List<TransformationPass> passes) { this(target,passes,new DefaultJavaScriptEmitter()); }
    /** Extension capabilities are shared across calls and must be thread-safe. */
    public TypeScriptTranspiler(JavaScriptTarget target, List<TransformationPass> passes, JavaScriptEmitter emitter) {
        this.options=TranspileOptions.builder().target(target).build();this.builtInPipeline=false;
        ArrayList<TransformationPass> copy=new ArrayList<>(passes); for(TransformationPass pass:copy)Objects.requireNonNull(pass);
        this.passes=Collections.unmodifiableList(copy);this.emitter=Objects.requireNonNull(emitter);
    }
    TypeScriptTranspiler(TranspileOptions options,List<TransformationPass> passes) {
        this.options=Objects.requireNonNull(options);this.builtInPipeline=false;this.passes=Collections.unmodifiableList(new ArrayList<>(passes));this.emitter=new DefaultJavaScriptEmitter();
    }
    public JavaScriptTarget target() { return options.target(); }
    public TranspileOptions options() { return options; }
    @Override public TranspileResult transpile(String sourceName,String source) { return transpileDetailed(sourceName,source).result(); }
    public TranspileReport transpileDetailed(String sourceName,String source) {
        Session session=new Session(sourceName, source);
        TranspileResult result=session.execute();
        return new TranspileReport(result,options.jsx().mode()==JsxMode.PRESERVE?OutputKind.JSX:OutputKind.JAVASCRIPT,
                options,new ArrayList<>(session.requirements),session.notices,
                !result.successful()&&options.debugArtifact()==DebugArtifactMode.LAST_VALID_STAGE?session.debug:null,session.sourceMap,session.sourceMapComplete);
    }
    private final class Session extends AbstractCompilation {
        final Set<RuntimeRequirement> requirements=new LinkedHashSet<>();
        final List<String> notices=new ArrayList<>();
        DebugArtifact debug;
        String sourceMap;
        boolean sourceMapComplete;
        final String original;
        com.pingsu.transpiler.internal.source.CompilationArtifact artifact;
        Session(String name,String source){super(name,source!=null&&source.startsWith("\uFEFF")?source.substring(1):source);original=source;}
        SourceParser.Language language() {
            switch(options.mediaType()) {
                case JS:return SourceParser.Language.JAVASCRIPT;
                case JSX:return SourceParser.Language.JSX;
                case TSX:return SourceParser.Language.TSX;
                case AUTO:return SourceParser.Language.TYPESCRIPT;
                default:return SourceParser.Language.TS;
            }
        }
        @Override protected TranspileResult compile() {
            SourceParser.Result parsed=new RecursiveDescentParser().parse(sourceName,source,language(),options.diagnostics()==DiagnosticMode.COLLECT?options.maxDiagnostics():1);
            if(!parsed.successful())return new TranspileResult("",parsed.diagnostics());
            transition(State.CREATED,State.PARSED);
            MediaType inputMedia=options.mediaType();
            if(inputMedia==MediaType.AUTO){String name=sourceName.toLowerCase(java.util.Locale.ROOT);inputMedia=name.endsWith(".tsx")||name.endsWith(".jsx")?MediaType.TSX:MediaType.TS;}
            debug=new DebugArtifact(source,"parsed-input",inputMedia);
            TransformationContext context=new TransformationContext(sourceName,source,parsed.program(),target());
            context.options(options);
            analyze(context);
            if(!context.diagnostics().isEmpty())return errors(context.diagnostics());
            for(TransformationPass pass:passes)if(pass instanceof DecoratorLoweringPass)((DecoratorLoweringPass)pass).configure(context);
            for(TransformationPass pass:passes) {
                pass.transform(context);
                if(!context.diagnostics().isEmpty())return errors(context.diagnostics());
            }
            transition(State.PARSED,State.TRANSFORMED);
            artifact=context.artifact(original);
            String transformed=artifact.text();
            if(options.module()==ModuleKind.COMMONJS) {
                try { String converted=new com.pingsu.transpiler.internal.lowering.CommonJsLowering().lower(com.pingsu.transpiler.internal.js.JsProgram.parse(sourceName,transformed));
                    if(!converted.equals(transformed))artifact=com.pingsu.transpiler.internal.source.CompilationArtifact.unmapped(converted);
                    transformed=converted; }
                catch(TargetFailure failure){List<Diagnostic> mapped=new ArrayList<>();for(Diagnostic d:failure.diagnostics())mapped.add(artifact.diagnostic(d,original));return errors(mapped);}
            }
            SourceParser.Result valid=new RecursiveDescentParser().parse(sourceName,transformed,options.jsx().mode()==JsxMode.PRESERVE?SourceParser.Language.JSX:SourceParser.Language.JAVASCRIPT);
            if(!valid.successful()&&builtInPipeline){List<Diagnostic> mapped=new ArrayList<>();for(Diagnostic d:valid.diagnostics())mapped.add(artifact.diagnostic(d,original));return errors(mapped);}
            if(valid.successful()) debug=new DebugArtifact(transformed,"typescript-erased",options.jsx().mode()==JsxMode.PRESERVE?MediaType.JSX:MediaType.JS);
            TranspileResult emitted;
            if(emitter instanceof DefaultJavaScriptEmitter) {
                com.pingsu.transpiler.internal.emit.Emission emission=((DefaultJavaScriptEmitter)emitter).emitConfigured(new com.pingsu.transpiler.internal.emit.EmitRequest(sourceName,original,artifact,options));
                emitted=emission.result;artifact=emission.artifact;if(emission.debug!=null)debug=emission.debug;
            } else emitted=emitter.emit(sourceName,transformed,target());
            if(!emitted.successful())return emitted;
            // Custom emitters retain the historical exact-output contract for default options.
            if(!(emitter instanceof DefaultJavaScriptEmitter))return emitted;
            try {
                String output=emitted.javaScript();
                if(options.comments()!=CommentMode.ALL||options.format()!=OutputFormat.AUTO||options.jsx().mode()==JsxMode.PRESERVE)
                    {artifact=OutputText.applyArtifact(sourceName,artifact,options);output=artifact.text();}
                if(!output.equals(artifact.text()))artifact=com.pingsu.transpiler.internal.source.CompilationArtifact.unmapped(output);
                if(options.sourceMap()!=SourceMapMode.NONE) {
                    sourceMap=com.pingsu.transpiler.internal.emit.SourceMapWriter.write(sourceName,original,options.sourceMapFile(),artifact);
                    sourceMapComplete=artifact.complete();
                    if(!sourceMapComplete)notices.add("SOURCE_MAP_INCOMPLETE: transformed stages without explicit provenance are unmapped; generated positions are not original source positions.");
                    if(options.sourceMap()==SourceMapMode.INLINE) output+="\n//# sourceMappingURL=data:application/json;charset=utf-8;base64,"+java.util.Base64.getEncoder().encodeToString(sourceMap.getBytes(java.nio.charset.StandardCharsets.UTF_8))+"\n";
                    else if(options.sourceMappingUrl()!=null)output+="\n//# sourceMappingURL="+options.sourceMappingUrl()+"\n";
                }
                return new TranspileResult(output,Collections.emptyList());
            } catch(TargetFailure failure){return errors(failure.diagnostics());}
        }
        TranspileResult errors(List<Diagnostic> diagnostics) {
            int count=options.diagnostics()==DiagnosticMode.FIRST_ERROR?1:options.maxDiagnostics();
            return new TranspileResult("",diagnostics.subList(0,Math.min(count,diagnostics.size())));
        }
        void checkModuleAwait(TransformationContext context,SyntaxNode n,int functions) {
            boolean function=Arrays.asList("functionDeclaration","functionExpression","arrowFunction","methodDeclaration","constructorDeclaration").contains(n.kind());
            if(function)functions++;
            if(functions==0 && n instanceof ParsedNode) {
                ParsedNode p=(ParsedNode)n;
                if(p.attribute("await").equals("true") || p.attribute("operator").equals("await"))context.error(n.range(),"JS_MODULE","COMMONJS does not support top-level await");
            }
            for(SyntaxNode child:n.children())checkModuleAwait(context,child,functions);
        }
        boolean iterationProtocol(TransformationContext context,SyntaxNode node) {
            if(!node.kind().equals("forStatement")||node.children().size()<2)return false;
            int start=node.children().get(0).range().end(),end=node.children().get(1).range().start();
            for(Token token:context.tokens())if(token.range().start()>=start&&token.range().end()<=end&&!token.trivia()&&token.text().equals("of"))return true;
            return false;
        }
        void analyze(TransformationContext context) {
            if(options.lexicalMode()==LexicalMode.LOOSE&&target()==JavaScriptTarget.ES5)
                notices.add("LOOSE lexical mode omits temporal dead zone and const assignment checks.");
            if(options.module()==ModuleKind.COMMONJS)checkModuleAwait(context,context.program(),0);
            context.program().walk(n->{
                if(context.diagnostics().size()>=(options.diagnostics()==DiagnosticMode.FIRST_ERROR?1:options.maxDiagnostics()))return false;
                String k=n.kind();
                if(com.pingsu.transpiler.internal.typescript.TypeOnlySyntax.DECLARATIONS.contains(k))return false;
                if(options.mediaType()==MediaType.MTS||options.mediaType()==MediaType.CTS) {
                    if(k.equals("typeAssertion")&&context.slice(n).startsWith("<"))context.error(n.range(),"TS_MEDIA","MTS/CTS require as assertions instead of angle-bracket assertions");
                    if(k.equals("arrowFunction"))for(SyntaxNode c:n.children())if(c.kind().equals("typeParameters")&&c.children().size()==1) {
                        boolean comma=false;for(Token t:context.tokens())if(c.range().contains(t.range())&&t.text().equals(","))comma=true;
                        if(!comma)context.error(c.range(),"TS_MEDIA","MTS/CTS single generic arrow parameter requires a trailing comma or constraint");
                    }
                }
                if(options.module()==ModuleKind.COMMONJS && (k.equals("importExpression")||k.equals("importMetaExpression"))) context.error(n.range(),"JS_MODULE","COMMONJS does not support "+k);
                if((builtInPipeline||emitter instanceof DefaultJavaScriptEmitter)&&target()==JavaScriptTarget.ES6 && (k.equals("bigintLiteral")||k.equals("importExpression")||k.equals("importMetaExpression")))context.error(n.range(),"JS_TARGET","ES6 cannot represent "+k);
                if((builtInPipeline||emitter instanceof DefaultJavaScriptEmitter)&&target()==JavaScriptTarget.ES5 && options.module()==ModuleKind.PRESERVE && (k.equals("importExpression")||k.equals("importMetaExpression")))context.error(n.range(),"JS_TARGET","ES5 scripts cannot contain ES modules");
                if(k.equals("bigintLiteral")) {
                    if(options.bigInt()==BigIntMode.REJECT) context.error(n.range(),"JS_BIGINT","BigInt is rejected by the selected host policy");
                    else requirements.add(new RuntimeRequirement("BigInt",false));
                }
                if(k.equals("jsxElement")&&options.jsx().mode()==JsxMode.REJECT)context.error(n.range(),"JSX_REJECTED","JSX is rejected by the selected output policy");
                if(options.module()==ModuleKind.SCRIPT && (k.equals("importDeclaration")||k.equals("exportDeclaration")||k.equals("importEqualsDeclaration")||k.equals("exportAssignment")))
                    context.error(n.range(),"JS_MODULE","SCRIPT output does not accept module declarations");
                if(n instanceof ParsedNode) {
                    ParsedNode p=(ParsedNode)n;
                    if(p.attribute("async").equals("true")&&(target()==JavaScriptTarget.ES5||target()==JavaScriptTarget.ES6))requirements.add(new RuntimeRequirement("Promise",false));
                    if(p.attribute("using").equals("true")&&target()!=JavaScriptTarget.PRESERVE)requirements.add(new RuntimeRequirement(p.attribute("await").equals("true")?"Symbol.asyncDispose":"Symbol.dispose",false));
                }
                if(target()==JavaScriptTarget.ES5&&(k.equals("arrayBinding")||k.equals("spreadElement")||iterationProtocol(context,n)||k.equals("yieldExpression")))requirements.add(new RuntimeRequirement("Symbol.iterator",true));
                if(target()==JavaScriptTarget.ES5&&(k.equals("classDeclaration")||k.equals("classExpression"))&&n instanceof ParsedNode&&((ParsedNode)n).attribute("derived").equals("true"))requirements.add(new RuntimeRequirement("Reflect.construct",true));
                if(k.equals("decorator")&&options.decorators()==DecoratorMode.STANDARD)requirements.add(new RuntimeRequirement("Symbol.metadata",true));
                if(k.equals("privateIdentifier")&&target()!=JavaScriptTarget.PRESERVE)requirements.add(new RuntimeRequirement("WeakMap",false));
                if(options.mediaType()==MediaType.MTS&&(k.equals("exportAssignment")||k.equals("importEqualsDeclaration"))) context.error(n.range(),"TS_MEDIA","MTS does not accept CommonJS TypeScript declarations");
                if(options.mediaType()==MediaType.CTS&&k.equals("importMetaExpression"))context.error(n.range(),"TS_MEDIA","CTS does not accept import.meta");
                return true;
            });
            if(options.runtimeCapabilities().isPresent())for(RuntimeRequirement requirement:requirements) {
                if(!requirement.hasFallback()&&!options.runtimeCapabilities().get().contains(requirement.capability()))
                    context.error(SourceRange.at(0),"JS_RUNTIME","Declared host capabilities do not include "+requirement.capability());
            }
        }
    }
}
