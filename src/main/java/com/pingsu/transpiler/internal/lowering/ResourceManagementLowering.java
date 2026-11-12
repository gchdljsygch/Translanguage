package com.pingsu.transpiler.internal.lowering;

import com.pingsu.transpiler.internal.emit.JavaScriptPrinter;
import com.pingsu.transpiler.internal.js.*;
import java.util.*;

/** Registers resources in their lexical scope and disposes them on every completion path. */
public final class ResourceManagementLowering implements LoweringPass {
    @Override public String lower(JsProgram program){return new Printer(program).print();}
    private static final class Printer extends JavaScriptPrinter {
        final ScopeAnalysis names;String register,dispose,environment;
        Printer(JsProgram program){super(program);names=new ScopeAnalysis(program);}
        @Override public String print(){String result=super.print();return register==null?result:result+helpers();}
        @Override protected String render(JsNode n){
            if(n.is("forStatement")&&!n.children().isEmpty()&&n.child(0).attribute("using").equals("true")) {
                JsNode left=n.child(0),right=n.child(1),body=n.child(2);
                if(!program.source().substring(left.range().end(),right.range().start()).trim().equals("of"))program.fail(left,"using loop bindings require for-of");
                String item=names.fresh("resource");
                ensureHelpers();String old=environment;environment=names.fresh("resources");
                String name=text(left.child(0).child(0));boolean async=left.attribute("await").equals("true");
                String inner="const "+name+"="+register+"("+environment+","+item+","+async+");"+render(body);
                String wrapped=protect(inner,async);environment=old;
                return "for"+(n.attribute("await").equals("true")?" await":"")+"(const "+item+" of "+render(right)+"){"+wrapped+"}";
            }
            if(n.is("switchStatement")&&n.children().stream().anyMatch(c->c.attribute("using").equals("true"))) {
                ensureHelpers();String old=environment;environment=names.fresh("resources");
                boolean async=n.children().stream().anyMatch(c->c.attribute("using").equals("true")&&c.attribute("await").equals("true"));
                String result="{"+protect(super.render(n),async)+"}";environment=old;return result;
            }
            if(n.is("program")||n.is("functionBody")||n.is("block")) {
                boolean resources=false,async=false;
                for(JsNode child:n.children())if(child.attribute("using").equals("true")){resources=true;async|=child.attribute("await").equals("true");}
                if(!resources)return super.render(n);
                if(names.dynamic())program.fail(n,"Resource lowering with direct eval or with cannot preserve lexical visibility");
                ensureHelpers();
                String old=environment;environment=names.fresh("resources");
                StringBuilder directives=new StringBuilder(),body=new StringBuilder(),modules=new StringBuilder();boolean prologue=true;
                for(JsNode child:n.children()) {
                    if(n.is("program")&&(child.is("importDeclaration")||child.is("exportDeclaration"))) {
                        if(child.is("exportDeclaration") && !(child.children().size()==1 && child.child(0).is("moduleItems") && child.child(0).children().isEmpty()))
                            program.fail(child,"Top-level using with live ESM exports requires a module conversion backend");
                        modules.append(render(child)); continue;
                    }
                    if(prologue&&child.is("expressionStatement")&&child.child(0).is("stringLiteral"))directives.append(render(child)).append(';');
                    else{prologue=false;body.append(render(child));}
                }
                String result=modules.toString()+directives+protect(body.toString(),async);
                environment=old;return n.is("program")?result:"{"+result+"}";
            }
            if(n.attribute("using").equals("true")) {
                if(environment==null)program.fail(n,"using requires a lexical resource scope");
                List<String> declarations=new ArrayList<>();
                for(JsNode d:n.children())declarations.add(render(d.child(0))+"="+register+"("+environment+","+render(d.child(1))+","+n.attribute("await")+")");
                return "const "+String.join(",",declarations)+";";
            }
            return super.render(n);
        }
        void ensureHelpers(){if(register==null){register=names.fresh("addResource");dispose=names.fresh("disposeResources");}}
        String protect(String body,boolean async){String error=names.fresh("resourceError");return "var "+environment+"={stack:[],failed:false};try{"+body+"}catch("+error+"){"
            +environment+".error="+error+";"+environment+".failed=true;}finally{"+(async?"await ":"")+dispose+"("+environment+");}";}
        String helpers(){
            return "\nfunction "+register+"(env,value,async){var method,sync=false;if(value!=null){if(typeof value!=='object'&&typeof value!=='function')throw new TypeError('Resource must be an object');"
                +"if(typeof Symbol==='undefined')throw new TypeError('Disposal symbols are unavailable');if(async)method=Symbol.asyncDispose&&value[Symbol.asyncDispose];"
                +"if(method==null){method=Symbol.dispose&&value[Symbol.dispose];sync=async;}if(typeof method!=='function')throw new TypeError('Resource is not disposable');"
                +"env.stack.push({value:value,method:method,async:async,sync:sync});}else if(async)env.stack.push({async:true});return value;}"
                +"\nfunction "+dispose+"(env){function fail(error){if(env.failed){if(typeof SuppressedError==='function')env.error=new SuppressedError(error,env.error,'An error was suppressed during disposal');"
                +"else{var suppressed=new Error('An error was suppressed during disposal');suppressed.name='SuppressedError';suppressed.error=error;suppressed.suppressed=env.error;env.error=suppressed;}}else{env.error=error;env.failed=true;}}"
                +"function next(){while(env.stack.length){var resource=env.stack.pop(),value;try{value=resource.method?Function.prototype.call.call(resource.method,resource.value):void 0;"
                +"if(resource.async)return Promise.resolve(resource.sync?void 0:value).then(next,function(error){fail(error);return next();});}catch(error){fail(error);if(resource.async)return Promise.resolve().then(next);}}"
                +"if(env.failed)throw env.error;}return next();}";
        }
    }
}
