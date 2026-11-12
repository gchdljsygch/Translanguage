package com.pingsu.transpiler;

import com.pingsu.transpiler.internal.emit.ScopedJavaScriptPrinter;
import com.pingsu.transpiler.internal.js.*;
import com.pingsu.transpiler.internal.parser.*;

/** Expands auto-accessors into a private backing field and native accessors before target lowering. */
public final class AutoAccessorLoweringPass implements TransformationPass {
    @Override public void transform(TransformationContext context) {
        boolean[] found={false};
        context.program().walk(n->{if(n.kind().equals("accessorModifier"))found[0]=true;return true;});
        if(!found[0])return;
        String source=context.render();
        SourceParser.Result parsed=new RecursiveDescentParser().parse(context.sourceName(),source,context.inputLanguage());
        if(!parsed.successful()){context.reportDiagnostics(parsed.diagnostics());return;}
        JsProgram program=new JsProgram(context.sourceName(),source,JsNode.from(parsed.program()),parsed.program().tokens());
        try {context.rewrite(new Printer(program).print());}
        catch(TargetFailure failure){context.reportDiagnostics(failure.diagnostics());}
    }
    private static final class Printer extends ScopedJavaScriptPrinter {
        Printer(JsProgram program){super(program);}
        @Override protected String render(JsNode n) {
            if(!n.is("propertyDeclaration")||!n.attribute("autoAccessor").equals("true"))return super.render(n);
            for(JsNode c:n.children())if(c.is("decorator"))program.fail(n,"Decorated auto-accessors require the accessor decorator protocol, which is not supported");
            JsNode key=null,initializer=null;
            for(JsNode c:n.children()) {
                if(c.is("accessorModifier")||c.is("typeModifier")||c.is("typeAnnotation"))continue;
                if(key==null)key=c;else initializer=c;
            }
            String backing="#"+scopes.fresh("accessor"),getter=render(key),setter=getter;
            if(key.is("computedName")){String cache=temporary();getter="["+cache+"="+render(key.child(0))+"]";setter="["+cache+"]";}
            String statik=n.attribute("static").equals("true")?"static ":"",parameter=scopes.fresh("accessorValue");
            return statik+backing+"="+(initializer==null?"void 0":render(initializer))+";"
                    +statik+"get "+getter+"(){return this."+backing+";}"
                    +statik+"set "+setter+"("+parameter+"){this."+backing+"="+parameter+";}";
        }
    }
}
