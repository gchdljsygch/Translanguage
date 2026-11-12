package com.pingsu.transpiler.internal.lowering;

import com.pingsu.transpiler.internal.emit.JavaScriptPrinter;
import com.pingsu.transpiler.internal.js.*;
import java.util.*;

/** Hoists declarations, never initializers, to their script/function variable scope. */
public final class LoopDeclarationHoisting implements LoweringPass {
    @Override public String lower(JsProgram program) { return new Printer(program).print(); }
    private static final class Printer extends JavaScriptPrinter {
        final Map<JsNode, LinkedHashSet<String>> declarations = new IdentityHashMap<>();
        final Set<JsNode> initializers = Collections.newSetFromMap(new IdentityHashMap<JsNode, Boolean>());
        final Set<JsNode> iterations = Collections.newSetFromMap(new IdentityHashMap<JsNode, Boolean>());
        Printer(JsProgram program) { super(program); index(program.root(), program.root()); }
        void index(JsNode n, JsNode scope) {
            if (n.is("functionBody")) scope=n;
            if (n.is("forStatement") && !n.children().isEmpty()) {
                JsNode first=n.child(0);
                if (first.is("variableStatement") && program.significantTokens(first).get(0).text().equals("var")) {
                    initializers.add(first);
                    for(com.pingsu.transpiler.syntax.Token token:program.significantTokens(n))if(token.range().start()>=first.range().end()){
                        if(token.text().equals("in")||token.text().equals("of"))iterations.add(first);break;
                    }
                    LinkedHashSet<String> names=declarations.computeIfAbsent(scope,k->new LinkedHashSet<>());
                    for (JsNode d:first.children()) {
                        if (!d.child(0).is("identifier")) program.fail(d,"Loop declaration hoisting requires lowered binding patterns");
                        names.add(text(d.child(0)));
                    }
                }
            }
            for (JsNode c:n.children()) index(c,scope);
        }
        @Override protected String render(JsNode n) {
            if (initializers.contains(n)) {
                List<String> values=new ArrayList<>();
                // for-in needs the binding reference; ordinary for may omit uninitialized declarators.
                boolean iteration=iterations.contains(n);
                for (JsNode d:n.children()) {
                    if (d.children().size()>1) values.add(text(d.child(0))+"="+render(d.child(1)));
                    else if (iteration) values.add(text(d.child(0)));
                }
                return String.join(",",values)+(text(n).trim().endsWith(";")?";":"");
            }
            if (!declarations.containsKey(n)) return super.render(n);
            int at=n.is("program")?n.range().start():n.range().start()+1;
            if(n.is("program") && program.source().startsWith("#!")) {
                int line=program.source().indexOf('\n'); at=line<0?program.source().length():line+1;
            }
            for(JsNode c:n.children()) {
                if(c.is("expressionStatement")&&c.child(0).is("stringLiteral")) at=c.range().end(); else break;
            }
            String insertion=";var "+String.join(",",declarations.get(n))+";";
            StringBuilder out=new StringBuilder();int cursor=n.range().start();boolean added=false;
            for(JsNode c:n.children()) {
                if(!added&&at<=c.range().start()){out.append(program.source(),cursor,at).append(insertion);cursor=at;added=true;}
                out.append(program.source(),cursor,c.range().start()).append(render(c));cursor=c.range().end();
            }
            if(!added){out.append(program.source(),cursor,at).append(insertion);cursor=at;}
            return out.append(program.source(),cursor,n.range().end()).toString();
        }
    }
}
