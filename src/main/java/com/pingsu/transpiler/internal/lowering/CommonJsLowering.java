package com.pingsu.transpiler.internal.lowering;

import com.pingsu.transpiler.internal.emit.JavaScriptPrinter;
import com.pingsu.transpiler.internal.js.*;
import com.pingsu.transpiler.syntax.*;
import java.util.*;

/** Single-file CommonJS translation. Imports read properties and exports expose live getters.
 * Default imports read .default for __esModule modules and the whole value for other CommonJS modules.
 * The host supplies require/exports/module and owns loading and the module cache.
 */
public final class CommonJsLowering implements LoweringPass {
    @Override public String lower(JsProgram program) { return new Printer(program).print(); }
    private static final class Printer extends JavaScriptPrinter {
        final ScopeAnalysis scopes;
        final Map<String,String> imports=new LinkedHashMap<>(),exports=new LinkedHashMap<>();
        final Map<JsNode,String> replacements=new IdentityHashMap<>();
        final Map<JsNode,JsNode> parents=new IdentityHashMap<>();
        final String require, exported, module;
        final Map<Integer,String> dependencies=new TreeMap<>();
        final List<String> stars=new ArrayList<>();
        boolean isModule;
        Printer(JsProgram program) {
            super(program);scopes=new ScopeAnalysis(program);
            require=scopes.fresh("require");exported=scopes.fresh("exports");module=scopes.fresh("module");
            index(program.root());
            for(JsNode n:program.root().children()) if(n.is("importDeclaration")||n.is("exportDeclaration"))isModule=true;
            if(isModule&&scopes.dynamic())program.fail(program.root(),"CommonJS conversion cannot preserve direct eval or with visibility");
            for(JsNode n:program.root().children())if(n.is("importDeclaration"))importDeclaration(n);
            for(JsNode n:program.root().children())if(n.is("exportDeclaration"))exportDeclaration(n);
        }
        void index(JsNode n){for(JsNode c:n.children()){parents.put(c,n);index(c);}}
        String dependency(JsNode node,String source){String ref=scopes.fresh("moduleValue");dependencies.put(node.range().start(),"var "+ref+"="+require+"("+source+");");return ref;}
        String moduleSource(JsNode n){
            if(!n.attribute("moduleSource").isEmpty())return n.attribute("moduleSource");
            for(Token t:program.significantTokens(n))if(t.kind()==TokenKind.STRING)return t.text();
            program.fail(n,"Missing static module specifier");return "";
        }
        String spelling(Token t){return t.kind()==TokenKind.STRING?StringLiterals.decode(t.text()):ScopeAnalysis.decode(t.text());}
        void importDeclaration(JsNode n){
            String ref=dependency(n,moduleSource(n));replacements.put(n,"");
            for(JsNode c:n.children()) {
                if(c.is("identifier"))imports.put(ScopeAnalysis.decode(text(c)),"("+ref+"&&"+ref+".__esModule?"+ref+".default:"+ref+")");
                else if(c.is("namespaceImport"))imports.put(c.attribute("localName"),ref);
                else if(c.is("moduleItems"))for(JsNode item:c.children()) {
                    List<Token> tokens=program.significantTokens(item);
                    imports.put(item.attribute("localName"),ref+"["+quote(spelling(tokens.get(0)))+"]");
                }
            }
        }
        void exportBinding(JsNode origin,String name,String expression){
            if(exports.putIfAbsent(name,expression)!=null)program.fail(origin,"Duplicate export "+name);
        }
        void bindingNames(JsNode n,List<String> names){
            if(!n.attribute("bindingName").isEmpty()){names.add(n.attribute("bindingName"));return;}
            if(n.is("bindingInitializer")||n.is("computedName"))return;
            for(JsNode c:n.children())bindingNames(c,names);
        }
        void exportDeclaration(JsNode n){
            List<Token> tokens=program.significantTokens(n);
            boolean defaults=tokens.size()>1&&tokens.get(1).text().equals("default");
            if(defaults) {
                JsNode value=n.child(0);String name;
                if((value.is("functionExpression")||value.is("classExpression"))&&!value.children().isEmpty()&&value.child(0).is("identifier")) {
                    name=text(value.child(0));replacements.put(n,render(value)+";");
                } else {
                    name=scopes.fresh("default");
                    if(value.is("functionExpression")) {
                        List<Token> ft=program.significantTokens(value);Token keyword=null;
                        for(Token t:ft)if(t.text().equals("function")){keyword=t;break;}
                        int insertion=keyword.range().end();
                        for(Token t:ft)if(t.range().start()>=insertion){if(t.text().equals("*"))insertion=t.range().end();break;}
                        String raw=render(value),prefix=program.source().substring(value.range().start(),insertion);
                        replacements.put(n,prefix+" "+name+raw.substring(prefix.length())+";");
                    } else replacements.put(n,"const "+name+"="+render(value)+";");
                }
                exportBinding(n,"default",name);return;
            }
            if(!n.attribute("moduleSource").isEmpty()) {
                String ref=dependency(n,moduleSource(n));
                if(!n.attribute("namespaceExport").isEmpty())exportBinding(n,n.attribute("namespaceExport"),ref);
                else if(n.children().isEmpty())stars.add(ref);
                else for(JsNode c:n.children())if(c.is("moduleItems"))for(JsNode item:c.children()){
                    List<Token> spec=program.significantTokens(item);String local=spelling(spec.get(0)),name=spelling(spec.get(spec.size()-1));
                    exportBinding(n,name,ref+"["+quote(local)+"]");
                }
                replacements.put(n,"");return;
            }
            if(n.children().isEmpty()){replacements.put(n,"");return;}
            JsNode child=n.child(0);
            if(child.is("moduleItems")) {
                for(JsNode item:child.children()) {
                    List<Token> spec=program.significantTokens(item);String local=spelling(spec.get(0)),name=spelling(spec.get(spec.size()-1));
                    exportBinding(n,name,imports.getOrDefault(local,local));
                }
                replacements.put(n,"");
            } else {
                List<String> names=new ArrayList<>();
                if(child.is("variableStatement"))for(JsNode d:child.children())bindingNames(d.child(0),names);
                else if((child.is("functionDeclaration")||child.is("classDeclaration"))&&!child.children().isEmpty()) names.add(text(child.child(0)));
                else program.fail(n,"Unsupported CommonJS export declaration "+child.kind());
                for(String name:names)exportBinding(n,name,name);
                replacements.put(n,render(child));
            }
        }
        boolean imported(JsNode n,String name){
            ScopeAnalysis.Scope owner=scopes.scope(n).resolve(name);
            return imports.containsKey(name)&&(owner==null||owner==scopes.scope(program.root()));
        }
        boolean written(JsNode n){
            JsNode use=n;
            for(JsNode parent=parents.get(use);parent!=null;use=parent,parent=parents.get(use)) {
                if(parent.is("memberExpression")||parent.is("computedName"))return false;
                if(parent.is("updateExpression")||parent.is("unaryExpression")&&(parent.attribute("operator").equals("++")||parent.attribute("operator").equals("--")))return true;
                if(parent.is("assignmentExpression"))return parent.child(0)==use;
                if(parent.is("forStatement"))return parent.child(0)==use;
                if(!(parent.is("parenthesizedExpression")||parent.is("objectMember")||parent.is("objectLiteral")||parent.is("arrayLiteral")||parent.is("spreadElement")))return false;
            }
            return false;
        }
        @Override protected String render(JsNode n) {
            if(replacements.containsKey(n))return replacements.get(n);
            if(n.is("importExpression")||n.is("importMetaExpression"))program.fail(n,"CommonJS conversion does not support "+n.kind());
            if(n.is("objectMember")&&n.children().size()==1&&n.attribute("spread").equals("false")) {
                JsNode key=n.child(0);String name=ScopeAnalysis.decode(text(key));
                if(imported(key,name)){if(written(key))program.fail(key,"Cannot assign to an imported binding");return text(key)+":"+imports.get(name);}
            }
            if(n.is("identifier")&&n.attribute("bindingName").isEmpty()) {
                String name=ScopeAnalysis.decode(text(n));
                if(imported(n,name)) {
                    JsNode use=n;while(parents.get(use)!=null&&parents.get(use).is("parenthesizedExpression"))use=parents.get(use);
                    JsNode parent=parents.get(use);
                    if(written(n))program.fail(n,"Cannot assign to an imported binding");
                    boolean call=parent!=null&&(parent.is("argumentsExpression")||parent.is("taggedTemplateExpression"))&&parent.child(0)==use;
                    return call?"(0,"+imports.get(name)+")":imports.get(name);
                }
            }
            return super.render(n);
        }
        @Override public String print() {
            if(!isModule)return super.print();
            StringBuilder prelude=new StringBuilder("'use strict';Object.defineProperty("+exported+",'__esModule',{value:true});");
            for(Map.Entry<String,String> e:exports.entrySet())prelude.append("Object.defineProperty(").append(exported).append(',').append(quote(e.getKey())).append(",{enumerable:true,get:function(){return ").append(e.getValue()).append(";}});");
            for(String dependency:dependencies.values())prelude.append(dependency);
            if(!stars.isEmpty()) {
                String owners=scopes.fresh("starOwners"),explicit=scopes.fresh("explicitExports");
                prelude.append("var ").append(owners).append("=Object.create(null),").append(explicit).append("=Object.create(null);");
                for(String key:exports.keySet())prelude.append(explicit).append('[').append(quote(key)).append("]=true;");
                for(String ref:stars)prelude.append("Object.keys(").append(ref).append(").forEach(function(k){if(k==='default'||k==='__esModule'||").append(explicit).append("[k])return;if(Object.prototype.hasOwnProperty.call(").append(owners).append(",k)){if(").append(owners).append("[k]!==").append(ref).append(")delete ").append(exported).append("[k];return;}").append(owners).append("[k]=").append(ref).append(";Object.defineProperty(").append(exported).append(",k,{enumerable:true,configurable:true,get:function(){return ").append(ref).append("[k];}});});");
            }
            String body=super.print(),hashbang="";
            if(body.startsWith("#!")){int line=body.indexOf('\n');hashbang=line<0?body+"\n":body.substring(0,line+1);body=line<0?"":body.substring(line+1);}
            return hashbang+"(function("+require+","+exported+","+module+"){"+prelude+body+"\n}).call(void 0,require,exports,module);";
        }
    }
}
