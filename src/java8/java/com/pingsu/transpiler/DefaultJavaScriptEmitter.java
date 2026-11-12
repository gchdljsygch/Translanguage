package com.pingsu.transpiler;

import com.pingsu.transpiler.internal.emit.*;
import com.pingsu.transpiler.internal.js.*;
import com.pingsu.transpiler.internal.lowering.*;
import com.pingsu.transpiler.internal.source.CompilationArtifact;
import java.util.*;

/** Self-contained emission. Reusable backends hold no per-compilation mutable state. */
public final class DefaultJavaScriptEmitter implements JavaScriptEmitter {
    @Override public TranspileResult emit(String name,String source,JavaScriptTarget target) {
        return emitConfigured(new EmitRequest(name,source,CompilationArtifact.original(source,0),TranspileOptions.builder().target(target).build())).result;
    }
    /** Internal options/provenance adapter; public extensions keep the original functional interface. */
    public Emission emitConfigured(EmitRequest request) {
        if(request.options.target()==JavaScriptTarget.PRESERVE)
            return new Emission(new TranspileResult(request.artifact.text(),Collections.emptyList()),request.artifact,null);
        Session session=new Session(request);TranspileResult result=session.execute();
        return new Emission(result,session.artifact,session.debug);
    }
    private static final class Session extends AbstractCompilation {
        final EmitRequest request;final JavaScriptTarget target;final TranspileOptions options;
        CompilationArtifact artifact;DebugArtifact debug;
        Session(EmitRequest request){super(request.sourceName,request.artifact.text());this.request=request;options=request.options;target=options.target();artifact=request.artifact;}
        JsProgram stage(String text,String name){
            if(!text.equals(artifact.text()))artifact=CompilationArtifact.unmapped(text);
            JsProgram program=JsProgram.parse(sourceName,text);debug=new DebugArtifact(text,name,MediaType.JS);return program;
        }
        String lower(LoweringPass pass,JsProgram program){
            return pass.lower(program);
        }
        @Override protected TranspileResult compile(){
            try {
                JsProgram input=stage(source,"emitter-input");transition(State.CREATED,State.PARSED);
                SyntaxTargetValidator validator=new SyntaxTargetValidator();validator.validateInput(input,target);
                input=stage(lower(new ResourceManagementLowering(),input),"resources");
                String fields=target==JavaScriptTarget.ES5&&!ClassFieldsLowering.hasPrivate(input.root())?input.source():lower(new ClassFieldsLowering(options.functionNames()),input);
                JsProgram lowered=stage(fields,"class-fields");
                if(target==JavaScriptTarget.ES6||target==JavaScriptTarget.ES5)lowered=stage(lower(new AsyncLowering(target==JavaScriptTarget.ES5),lowered),"async");
                if(target==JavaScriptTarget.ES6)lowered=stage(lower(new ObjectRestLowering(),lowered),"object-rest");
                String result=target==JavaScriptTarget.ES5?lower(new Es5Lowering(options),lowered)
                        :target==JavaScriptTarget.ES6?lower(new RegularLowering(),lowered)
                        :new JavaScriptPrinter(lowered){@Override protected String render(JsNode node){if(node.is("numericLiteral")||node.is("bigintLiteral"))return text(node).replace("_","");return super.render(node);}}.print();
                transition(State.PARSED,State.TRANSFORMED);
                lowered=stage(result,"syntax-target");
                if(options.loopInitializer()==LoopInitializerMode.HOIST_DECLARATIONS)lowered=stage(lower(new LoopDeclarationHoisting(),lowered),"loop-declarations");
                validator.validate(lowered,target);
                if(options.format()!=OutputFormat.COMPACT)artifact=new ReadableJavaScriptPrinter(lowered).printArtifact(artifact);
                validator.validate(JsProgram.parse(sourceName,artifact.text()),target);
                debug=new DebugArtifact(artifact.text(),"formatted-output",MediaType.JS);
                return new TranspileResult(artifact.text(),Collections.emptyList());
            }catch(TargetFailure failure){
                if(failure.source()!=null&&!failure.source().equals(artifact.text()))artifact=CompilationArtifact.unmapped(failure.source());
                List<Diagnostic> mapped=new ArrayList<>();for(Diagnostic d:failure.diagnostics())mapped.add(artifact.diagnostic(d,request.original));
                return new TranspileResult("",mapped);
            }
        }
    }
}
