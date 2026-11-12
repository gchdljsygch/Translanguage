package com.pingsu.transpiler.internal.lowering;

import com.pingsu.transpiler.internal.emit.JavaScriptPrinter;
import com.pingsu.transpiler.internal.js.*;
import com.pingsu.transpiler.syntax.Token;
import java.util.*;

/** ES5 lexical environments: cells retain TDZ, immutable bindings and per-iteration captures. */
final class Es5LexicalLowering implements LoweringPass {
    private final com.pingsu.transpiler.LexicalMode mode;
    Es5LexicalLowering() { this(com.pingsu.transpiler.LexicalMode.STRICT); }
    Es5LexicalLowering(com.pingsu.transpiler.LexicalMode mode) { this.mode=mode; }
    @Override public String lower(JsProgram program) { return new Printer(program, mode).print(); }
    private static final class Binding {
        boolean boxed,light;
        final JsNode declaration;
        final String cell;
        final boolean constant;
        final ScopeAnalysis.Scope scope;
        Binding(String cell, boolean constant, ScopeAnalysis.Scope scope,JsNode declaration){this.cell=cell;this.constant=constant;this.scope=scope;this.declaration=declaration;}
    }
    private static final class Printer extends JavaScriptPrinter {
        private final ScopeAnalysis scopes;
        private final Map<ScopeAnalysis.Scope,Map<String,Binding>> bindings=new IdentityHashMap<>();
        private final Map<JsNode,JsNode> parents=new IdentityHashMap<>();
        private final String make,init,clone;
        private final boolean loose;
        private boolean clones;
        Printer(JsProgram program, com.pingsu.transpiler.LexicalMode mode){super(program);loose=mode==com.pingsu.transpiler.LexicalMode.LOOSE;scopes=new ScopeAnalysis(program);make=scopes.fresh("lexical");init=scopes.fresh("initialize");clone=scopes.fresh("iteration");index(program.root());boxCaptures(program.root());if(!loose)analyzeLightBindings();}
        private void boxCaptures(JsNode n){if(n.is("functionExpression")||n.is("functionDeclaration")){Set<Binding> values=new LinkedHashSet<>();capture(n,n,values);for(Binding b:values)b.boxed=true;}for(JsNode c:n.children())boxCaptures(c);}
        private boolean cell(Binding b){return !loose&&!b.light||b.boxed;}
        private String value(Binding b){return b.cell+(cell(b)?".v":"");}
        // A direct, non-captured declaration dominates every subsequent reference in a statement list.
        // Switch cases and loop initializers are deliberately excluded. Const writes retain checked cells.
        private void analyzeLightBindings(){
            for(Map<String,Binding> values:bindings.values())for(Binding b:values.values()){
                JsNode owner=parents.get(b.declaration);
                b.light=!b.boxed&&owner!=null&&(owner.is("program")||owner.is("block")||owner.is("functionBody"));
            }
            checkReferences(program.root());
        }
        private void checkReferences(JsNode n){
            if(n.is("identifier")&&n.attribute("bindingName").isEmpty()){
                Binding b=binding(n);
                if(b!=null&&b.light&&(n.range().start()<b.declaration.range().end()||b.constant&&written(n)))b.light=false;
            }
            for(JsNode c:n.children())checkReferences(c);
        }
        private boolean written(JsNode n){
            JsNode use=n;
            for(JsNode parent=parents.get(use);parent!=null;use=parent,parent=parents.get(use)){
                if(parent.is("memberExpression")||parent.is("computedName"))return false;
                if(parent.is("updateExpression")||parent.is("unaryExpression")&&(parent.attribute("operator").equals("++")||parent.attribute("operator").equals("--")))return true;
                if(parent.is("assignmentExpression")||parent.is("forStatement"))return parent.child(0)==use;
                if(!(parent.is("parenthesizedExpression")||parent.is("arrayLiteral")||parent.is("objectLiteral")||parent.is("objectMember")||parent.is("spreadElement")))return false;
            }
            return false;
        }
        private void index(JsNode node){
            if(node.is("variableStatement")){
                String kind=program.significantTokens(node).get(0).text();
                if(!kind.equals("var"))for(JsNode declaration:node.children()){
                    JsNode name=declaration.child(0);if(!name.is("identifier"))program.fail(name,"Unlowered ES5 lexical binding");
                    ScopeAnalysis.Scope scope=scopes.scope(name);
                    bindings.computeIfAbsent(scope,k->new LinkedHashMap<>()).put(ScopeAnalysis.decode(text(name)),new Binding(scopes.fresh("binding"),kind.equals("const"),scope,node));
                }
            }
            for(JsNode child:node.children()){parents.put(child,node);index(child);}
        }
        @Override public String print(){
            String result=super.print();if(bindings.isEmpty()||loose||bindings.values().stream().allMatch(values->values.values().stream().allMatch(b->b.light)))return result;
            return result+"\nfunction "+make+"(constant){var initialized=false,value;var cell={initialize:function(v){if(initialized)throw new ReferenceError('Binding already initialized');value=v;initialized=true;return v;}};Object.defineProperty(cell,'v',{get:function(){if(!initialized)throw new ReferenceError('Binding before initialization');return value;},set:function(v){if(!initialized)throw new ReferenceError('Binding before initialization');if(constant)throw new TypeError('Assignment to constant variable');value=v;}});return cell;}"
                +"\nfunction "+init+"(cell,value){return cell.initialize(value);}"
                +(clones?"\nfunction "+clone+"(cell){var copy="+make+"(false);copy.initialize(cell.v);return copy;}":"");
        }
        private Binding binding(JsNode node){String name=ScopeAnalysis.decode(text(node));ScopeAnalysis.Scope scope=scopes.scope(node).resolve(name);Map<String,Binding> values=bindings.get(scope);return values==null?null:values.get(name);}
        private List<Binding> owned(JsNode n){Map<String,Binding> values=bindings.get(scopes.scope(n));return values==null?Collections.emptyList():new ArrayList<>(values.values());}
        private String declarations(JsNode n){List<String> values=new ArrayList<>();for(Binding b:owned(n))values.add(b.cell+"="+(!cell(b)?"void 0":loose?"{v:void 0}":make+"("+b.constant+")"));return values.isEmpty()?"":"var "+String.join(",",values)+";";}
        @Override protected String render(JsNode n){
            if(n.is("identifier")){
                Binding b=binding(n);if(b==null)return text(n);
                JsNode parent=parents.get(n);
                if(parent!=null&&parent.is("unaryExpression")&&parent.attribute("operator").equals("delete"))program.fail(n,"ES5 delete of a lexical binding is not supported");
                JsNode call=n;while(parents.get(call)!=null&&parents.get(call).is("parenthesizedExpression"))call=parents.get(call);
                JsNode use=parents.get(call);return use!=null&&use.is("argumentsExpression")&&use.child(0)==call?"(0,"+value(b)+")":value(b);
            }
            if(n.is("variableStatement")&&!program.significantTokens(n).get(0).text().equals("var")){
                if(scopes.dynamic())program.fail(n,"ES5 lexical lowering cannot preserve direct eval or with visibility");
                List<String> values=new ArrayList<>();for(JsNode d:n.children()){Binding b=binding(d.child(0));values.add(loose||b.light?value(b)+"="+(d.children().size()>1?render(d.child(1)):"void 0"):init+"("+b.cell+","+(d.children().size()>1?render(d.child(1)):"void 0")+")");}
                return String.join(",",values)+(text(n).trim().endsWith(";")?";":"");
            }
            if(n.is("program")||n.is("functionBody")||n.is("block"))return body(n);
            if(n.is("switchStatement")&&!owned(n).isEmpty())return "{"+declarations(n)+super.render(n)+"}";
            if(n.is("forStatement")&&!owned(n).isEmpty())return loop(n);
            if(n.is("functionExpression")){
                Set<Binding> captures=new LinkedHashSet<>();capture(n,n,captures);String rendered=super.render(n);
                if(captures.isEmpty())return rendered;
                List<String> cells=new ArrayList<>();for(Binding b:captures)if(cell(b))cells.add(b.cell);
                if(cells.isEmpty())return rendered;
                return "(function("+String.join(",",cells)+"){return "+rendered+";})("+String.join(",",cells)+")";
            }
            if(n.is("functionDeclaration")){
                Set<Binding> captures=new LinkedHashSet<>();capture(n,n,captures);
                if(!captures.isEmpty())for(JsNode p=parents.get(n);p!=null;p=parents.get(p)){
                    if(p.is("forStatement")||p.is("whileStatement")||p.is("doStatement"))program.fail(n,"ES5 function declarations capturing loop bindings require a function expression");
                    if(p.is("functionBody"))break;
                }
            }
            return super.render(n);
        }
        private void capture(JsNode owner,JsNode n,Set<Binding> captured){
            if(n.is("identifier")){Binding b=binding(n);if(b!=null){ScopeAnalysis.Scope s=b.scope;boolean local=false;while(s!=null){if(s==scopes.scope(owner)){local=true;break;}s=s.parent();}if(!local)captured.add(b);}}
            for(JsNode c:n.children())capture(owner,c,captured);
        }
        private String body(JsNode n){
            String declaration=declarations(n);if(declaration.isEmpty())return super.render(n);
            int insertion=n.is("program")?n.range().start():n.range().start()+1;
            for(JsNode statement:n.children()){if(statement.is("expressionStatement")&&statement.child(0).is("stringLiteral"))insertion=statement.range().end();else break;}
            StringBuilder out=new StringBuilder();int cursor=n.range().start();boolean added=false;
            for(JsNode c:n.children()){
                if(!added&&insertion<=c.range().start()){out.append(program.source(),cursor,insertion).append(insertion==n.range().start()||insertion==n.range().start()+1?"":";").append(declaration);cursor=insertion;added=true;}
                out.append(program.source(),cursor,c.range().start()).append(render(c));cursor=c.range().end();
            }
            if(!added){out.append(program.source(),cursor,insertion).append(insertion==n.range().start()||insertion==n.range().start()+1?"":";").append(declaration);cursor=insertion;}
            return out.append(program.source(),cursor,n.range().end()).toString();
        }
        private String loop(JsNode n){
            List<Token> tokens=program.significantTokens(n);List<Token> semicolons=new ArrayList<>();int depth=0;
            for(Token t:tokens){if(t.text().equals("("))depth++;else if(t.text().equals(")")){if(--depth==0)break;}else if(t.text().equals(";")&&depth==1)semicolons.add(t);}
            if(semicolons.size()!=2)program.fail(n,"ES5 lexical for-in bindings are not supported; use var or for-of");
            JsNode initializer=n.child(0);String declaration=declarations(n);String dummy=scopes.fresh("loopInit");
            String start=declaration.substring(0,declaration.length()-1)+","+dummy+"=("+render(initializer)+")";
            StringBuilder copies=new StringBuilder();for(Binding b:owned(n))if(!b.constant&&cell(b)){clones=true;copies.append(b.cell).append('=').append(loose?"{v:"+b.cell+".v}":clone+"("+b.cell+")").append(",");}
            if(copies.length()>0)start=start.substring(0,start.length()-1)+","+copies+"void 0)";
            int insert=semicolons.get(1).range().end(),cursor=n.range().start();StringBuilder out=new StringBuilder();boolean added=false;
            JsNode body=n.child(n.children().size()-1);boolean update=false;for(JsNode c:n.children())if(c!=body&&c.range().start()>=insert)update=true;
            if(!update&&copies.length()>0)copies.setLength(copies.length()-1);
            for(JsNode c:n.children()){
                if(!added&&insert<=c.range().start()){out.append(program.source(),cursor,insert).append(copies);cursor=insert;added=true;}
                out.append(program.source(),cursor,c.range().start()).append(c==initializer?start:render(c));cursor=c.range().end();
            }
            return out.append(program.source(),cursor,n.range().end()).toString();
        }
    }
}
