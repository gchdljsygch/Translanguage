package com.pingsu.transpiler.internal.lowering;

import com.pingsu.transpiler.internal.emit.JavaScriptPrinter;
import com.pingsu.transpiler.internal.js.*;
import com.pingsu.transpiler.syntax.Token;
import java.util.*;

/** Compiles generator continuations to ES5 states with explicit abrupt-completion routing. */
public final class GeneratorLowering implements LoweringPass {
    @Override public String lower(JsProgram program) { return new Printer(program).print(); }

    private static final class Printer extends JavaScriptPrinter {
        final ScopeAnalysis names;
        String runtime;
        Machine active;
        Printer(JsProgram program) { super(program); names=new ScopeAnalysis(program); }
        JsProgram sourceProgram() { return program; }
        String fresh(String purpose) { return names.fresh(purpose); }
        boolean function(JsNode n) { return n.is("functionDeclaration") || n.is("functionExpression"); }
        @Override public String print() {
            String source=super.print();
            return runtime==null?source:source+"\n"+GeneratorRuntime.source(runtime);
        }
        @Override protected String render(JsNode n) {
            if(function(n)) {
                Machine old=active; active=null;
                try {
                    if(n.attribute("generator").equals("true")) {
                        if(runtime==null)runtime=fresh("generator");
                        return new Machine(this,n).compile();
                    }
                    return super.render(n);
                } finally { active=old; }
            }
            if(active!=null && n.is("identifier") && text(n).equals("arguments")
                    && names.scope(n).resolve("arguments")==names.scope(active.owner).resolve("arguments")) return active.arguments;
            return super.render(n);
        }
        String ordinary(JsNode n) { return render(n); }
    }

    /** A compilation-local state graph; a state is closed exactly once before emission. */
    private static final class Machine {
        final Printer printer;
        final JsProgram program;
        final JsNode owner;
        final String context, arguments;
        final List<StringBuilder> states=new ArrayList<>();
        final Set<String> variables=new LinkedHashSet<>();
        final List<String> declarations=new ArrayList<>();
        final Deque<Jump> jumps=new ArrayDeque<>();
        final Map<ScopeAnalysis.Scope,Map<String,String>> catches=new IdentityHashMap<>();
        int current, depth;
        Machine(Printer printer,JsNode owner) {
            this.printer=printer;this.program=printer.sourceProgram();this.owner=owner;
            context=printer.fresh("state");arguments=printer.fresh("arguments");current=state();
        }
        int state() { states.add(new StringBuilder());return states.size()-1; }
        void emit(String code) { states.get(current).append(code); }
        void jump(int target) { emit(context+".pc="+target+";continue;"); }
        String temp() { String name=printer.fresh("resume");variables.add(name);return name; }
        String text(JsNode n) { return program.text(n); }
        JsNode part(JsNode n,String kind) { for(JsNode c:n.children())if(c.is(kind))return c;return null; }
        boolean suspended(JsNode n) {
            if(printer.function(n))return false;
            if(n.is("yieldExpression"))return true;
            for(JsNode c:n.children())if(suspended(c))return true;
            return false;
        }
        String compile() {
            Machine previous=printer.active;printer.active=this;
            JsNode body=part(owner,"functionBody"),params=part(owner,"parameters"),id=part(owner,"identifier");
            String name=id==null?printer.fresh("generatorFunction"):text(id);
            String directives="";
            for(JsNode s:body.children()){
                if(s.is("expressionStatement")&&s.child(0).is("stringLiteral"))directives+=text(s)+";";else break;
            }
            collect(body);
            statements(body.children());emit("return [2,void 0];");
            StringBuilder cases=new StringBuilder();
            for(int i=0;i<states.size();i++)cases.append("case ").append(i).append(':').append(states.get(i));
            String result="function "+name+printer.ordinary(params)+"{"+directives
                    +"if(this instanceof "+name+")throw new TypeError('Generator is not a constructor');"
                    +"var "+arguments+"=arguments"+(variables.isEmpty()?"":","+String.join(",",variables))+";"
                    +String.join("",declarations)+"return "+printer.runtime+"(this,function("+context+"){while(true){switch("
                    +context+".pc){"+cases+"default:return [2,void 0];}}},"+name+".prototype);}";
            printer.active=previous;
            return result;
        }
        void collect(JsNode n) {
            if(printer.function(n)) {
                if(n.is("functionDeclaration"))declarations.add(printer.ordinary(n));
                return;
            }
            if(n.is("variableDeclaration"))variables.add(text(n.child(0)));
            if(n.is("tryStatement"))for(JsNode c:n.children())if(!c.is("block")) {
                String name=printer.fresh("caught");variables.add(name);
                catches.computeIfAbsent(printer.names.scope(c),k->new HashMap<>()).put(text(c),name);
            }
            for(JsNode c:n.children())collect(c);
        }
        String ordinary(JsNode n) {
            if(n.is("identifier")) {
                Map<String,String> scope=catches.get(printer.names.scope(n).resolve(text(n)));
                if(scope!=null&&scope.containsKey(text(n)))return scope.get(text(n));
            }
            if(printer.function(n))return printer.ordinary(n);
            StringBuilder out=new StringBuilder();int cursor=n.range().start();
            for(JsNode c:n.children()) {out.append(program.source(),cursor,c.range().start()).append(ordinary(c));cursor=c.range().end();}
            if(n.children().isEmpty())return printer.ordinary(n);
            return out.append(program.source(),cursor,n.range().end()).toString();
        }
        String atom(JsNode n) { String value=value(n),saved=temp();emit(saved+"=("+value+");");return saved; }
        JsNode unwrap(JsNode n) { while(n.is("parenthesizedExpression"))n=n.child(0);return n; }
        String reference(JsNode n) {
            n=unwrap(n);
            if(n.is("identifier"))return ordinary(n);
            if(n.is("memberExpression")) {
                String object=atom(n.child(0));JsNode key=n.child(1);
                return object+(key.is("propertyName")?"."+text(key):"["+atom(key)+"]");
            }
            program.fail(n,"Unsupported generator assignment target");return "";
        }
        String value(JsNode n) {
            if(!suspended(n))return ordinary(n);
            if(n.is("yieldExpression")) {
                String yielded=n.children().isEmpty()?"void 0":value(n.child(0));
                int resume=state();boolean delegate=program.significantTokens(n).size()>1&&program.significantTokens(n).get(1).text().equals("*");
                emit(context+".pc="+resume+";return ["+(delegate?4:1)+","+yielded+"];");current=resume;
                return context+".value";
            }
            if(n.is("parenthesizedExpression"))return "("+value(n.child(0))+")";
            if(n.is("conditionalExpression")||n.is("binaryExpression")&&(n.attribute("operator").equals("&&")||n.attribute("operator").equals("||"))) {
                String first=atom(n.child(0)),result=temp();int yes=state(),no=state(),end=state();
                emit(context+".pc="+first+"?"+yes+":"+no+";continue;");
                current=yes;emit(result+"="+(n.is("conditionalExpression")?value(n.child(1)):n.attribute("operator").equals("&&")?value(n.child(1)):first)+";");jump(end);
                current=no;emit(result+"="+(n.is("conditionalExpression")?value(n.child(2)):n.attribute("operator").equals("||")?value(n.child(1)):first)+";");jump(end);
                current=end;return result;
            }
            if(n.is("binaryExpression")) {String left=atom(n.child(0)),right=value(n.child(1));return "("+left+" "+n.attribute("operator")+" "+right+")";}
            if(n.is("assignmentExpression")) {
                String ref=reference(n.child(0)),operator=n.attribute("operator"),left="";
                if(!operator.equals("=")){left=temp();emit(left+"="+ref+";");}
                String right=value(n.child(1));return "("+ref+"="+(operator.equals("=")?right:"("+left+operator.substring(0,operator.length()-1)+"("+right+"))")+")";
            }
            if(n.is("argumentsExpression")||n.is("newExpression")) {
                JsNode callee=unwrap(n.child(0));String receiver="void 0",callable;
                if(n.is("argumentsExpression")&&callee.is("memberExpression")) {
                    receiver=atom(callee.child(0));JsNode key=callee.child(1);callable=temp();
                    emit(callable+"="+receiver+(key.is("propertyName")?"."+text(key):"["+atom(key)+"]")+";");
                } else callable=atom(n.child(0));
                List<String> args=new ArrayList<>();if(n.children().size()>1)for(JsNode a:n.child(1).children())args.add(atom(a));
                return n.is("newExpression")?"new (Function.prototype.bind.apply("+callable+",[null"+(args.isEmpty()?"":","+String.join(",",args))+"]))()"
                        :"Function.prototype.apply.call("+callable+","+receiver+",["+String.join(",",args)+"])";
            }
            if(n.is("memberExpression"))return reference(n);
            if(n.is("unaryExpression")) {
                String op=n.attribute("operator");return "("+op+" "+(op.equals("delete")?reference(n.child(0)):value(n.child(0)))+")";
            }
            if(n.is("updateExpression")) {
                String ref=reference(n.child(0));List<Token> tokens=program.significantTokens(n);String first=tokens.get(0).text();
                return first.equals("++")||first.equals("--")?"("+first+ref+")":"("+ref+tokens.get(tokens.size()-1).text()+")";
            }
            if(n.is("arrayLiteral")||n.is("objectLiteral")) {
                StringBuilder out=new StringBuilder();int cursor=n.range().start();
                for(JsNode child:n.children()) {
                    String rendered;
                    if(n.is("objectLiteral")) {
                        if(part(child,"parameters")!=null)rendered=ordinary(child);
                        else rendered=text(child.child(0))+":"+atom(child.child(1));
                    } else rendered=atom(child);
                    out.append(program.source(),cursor,child.range().start()).append(rendered);cursor=child.range().end();
                }
                return out.append(program.source(),cursor,n.range().end()).toString();
            }
            program.fail(n,"Unsupported suspended generator expression: "+n.kind());return "";
        }
        void statements(List<JsNode> nodes) { for(JsNode n:nodes)statement(n,""); }
        void abrupt(String operation) { emit("return "+operation+";");current=state(); }
        void statement(JsNode n,String label) {
            if(n.is("block")||n.is("functionBody")){statements(n.children());return;}
            if(n.is("functionDeclaration"))return;
            if(n.is("variableStatement")) {for(JsNode d:n.children())if(d.children().size()>1)emit(text(d.child(0))+"="+value(d.child(1))+";");return;}
            if(n.is("expressionStatement")){emit(value(n.child(0))+";");return;}
            if(n.is("returnStatement")||n.is("throwStatement")){String v=n.children().isEmpty()?"void 0":value(n.child(0));abrupt("["+(n.is("returnStatement")?2:3)+","+v+"]");return;}
            if(n.is("ifStatement")) {
                String condition=value(n.child(0));int yes=state(),no=state(),end=state();emit(context+".pc="+condition+"?"+yes+":"+no+";continue;");
                current=yes;statement(n.child(1),"");jump(end);current=no;if(n.children().size()>2)statement(n.child(2),"");jump(end);current=end;return;
            }
            if(n.is("labelledStatement")) {
                String own=n.attribute("name");JsNode body=n.child(0);
                if(body.is("forStatement")||body.is("whileStatement")||body.is("doStatement")){statement(body,own);return;}
                int end=state();jumps.push(new Jump(own,end,-1,depth));statement(body,"");jumps.pop();jump(end);current=end;return;
            }
            if(n.is("breakStatement")||n.is("continueStatement")) {
                List<Token> tokens=program.significantTokens(n);String target=tokens.size()>1&&!tokens.get(1).text().equals(";")?tokens.get(1).text():"";
                boolean continuing=n.is("continueStatement");
                for(Jump j:jumps)if((target.isEmpty()||j.label.equals(target))&&(!continuing||j.next>=0)) {
                    abrupt("[0,"+(continuing?j.next:j.end)+","+j.depth+"]");return;
                }
                program.fail(n,"Unknown generator jump target");
            }
            if(n.is("forStatement")||n.is("whileStatement")||n.is("doStatement")){loop(n,label);return;}
            if(n.is("tryStatement")){tryStatement(n);return;}
            if(n.is("switchStatement")){switchStatement(n);return;}
            if(suspended(n))program.fail(n,"Unsupported suspended generator statement: "+n.kind());
            emit(ordinary(n));
        }
        void loop(JsNode n,String label) {
            JsNode body=n.child(n.children().size()-1),init=null,test=null,update=null;
            if(n.is("doStatement")){body=n.child(0);test=n.child(1);}
            else if(n.is("whileStatement"))test=n.child(0);
            else {
                List<Token> semicolons=new ArrayList<>();int nesting=0;
                for(Token token:program.significantTokens(n)) {
                    if(token.text().equals("("))nesting++;
                    else if(token.text().equals(")")){if(--nesting==0)break;}
                    else if(token.text().equals(";")&&nesting==1)semicolons.add(token);
                }
                if(semicolons.size()!=2){forIn(n,label);return;}
                for(JsNode c:n.children())if(c!=body) {
                    if(c.range().end()<=semicolons.get(0).range().start())init=c;
                    else if(c.range().start()<semicolons.get(1).range().start())test=c;else update=c;
                }
            }
            if(init!=null){if(init.is("variableStatement"))statement(init,"");else emit(value(init)+";");}
            int check=state(),run=state(),advance=state(),end=state();jump(n.is("doStatement")?run:check);
            jumps.push(new Jump(label,end,advance,depth));current=check;
            emit(context+".pc="+(test==null?"true":value(test))+"?"+run+":"+end+";continue;");
            current=run;statement(body,"");jump(advance);current=advance;if(update!=null)emit(value(update)+";");jump(check);
            jumps.pop();current=end;
        }
        void forIn(JsNode n,String label) {
            JsNode left=n.child(0);String object=atom(n.child(1)),keys=temp(),index=temp(),key=temp();
            emit(keys+"=[];for("+key+" in "+object+")"+keys+".push("+key+");"+index+"=0;");
            int check=state(),run=state(),end=state();jump(check);current=check;
            emit("while("+index+"<"+keys+".length&&!("+keys+"["+index+"] in "+object+"))"+index+"++;"+context+".pc="+index+"<"+keys+".length?"+run+":"+end+";continue;");
            jumps.push(new Jump(label,end,check,depth));current=run;
            emit((left.is("variableStatement")?text(left.child(0).child(0)):reference(left))+"="+keys+"["+index+"++];");
            statement(n.child(2),"");jump(check);jumps.pop();current=end;
        }
        void tryStatement(JsNode n) {
            List<JsNode> c=n.children();boolean hasCatch=false;
            for(Token token:program.significantTokens(n))if(token.range().start()>=c.get(0).range().end()&&token.range().end()<=c.get(1).range().start()&&token.text().equals("catch"))hasCatch=true;
            int catchIndex=hasCatch?(c.size()>1&&!c.get(1).is("block")?2:1):-1;
            JsNode binding=catchIndex==2?c.get(1):null,handler=hasCatch?c.get(catchIndex):null;
            int finallyIndex=hasCatch?catchIndex+1:1;JsNode fin=finallyIndex<c.size()?c.get(finallyIndex):null;
            int start=state(),caught=handler==null?-1:state(),cleanup=fin==null?-1:state(),end=state(),outer=depth;
            emit(context+".handlers.push({caught:"+caught+",cleanup:"+cleanup+",phase:0});");jump(start);
            depth++;current=start;statement(c.get(0),"");emit("return [0,"+end+","+outer+"];");
            if(handler!=null){current=caught;if(binding!=null)emit(ordinary(binding)+"="+context+".error;");statement(handler,"");emit("return [0,"+end+","+outer+"];");}
            if(fin!=null){current=cleanup;statement(fin,"");emit("return [5];");}
            depth=outer;current=end;
        }
        void switchStatement(JsNode n) {
            String discriminant=atom(n.child(0));int end=state();List<Clause> clauses=new ArrayList<>();Clause clause=null;
            List<Token> tokens=program.significantTokens(n);int cursor=n.child(0).range().end();
            for(int i=1;i<n.children().size();i++) {
                JsNode child=n.child(i);boolean test=false;
                for(Token token:tokens)if(token.range().start()>=cursor&&token.range().end()<=child.range().start()) {
                    if(token.text().equals("default")){clause=new Clause(null,state());clauses.add(clause);}
                    if(token.text().equals("case")){clause=new Clause(child,state());clauses.add(clause);test=true;}
                }
                if(!test){if(clause==null)program.fail(n,"Invalid generator switch clause");clause.body.add(child);}
                cursor=child.range().end();
            }
            for(Token token:tokens)if(token.range().start()>=cursor&&token.text().equals("default"))clauses.add(new Clause(null,state()));
            int fallback=end;for(Clause c:clauses)if(c.test==null)fallback=c.entry;
            for(Clause c:clauses)if(c.test!=null){String test=value(c.test);int next=state();emit(context+".pc="+discriminant+"===("+test+")?"+c.entry+":"+next+";continue;");current=next;}
            jump(fallback);jumps.push(new Jump("",end,-1,depth));
            for(int i=0;i<clauses.size();i++){Clause c=clauses.get(i);current=c.entry;statements(c.body);jump(i+1<clauses.size()?clauses.get(i+1).entry:end);}
            jumps.pop();current=end;
        }
    }
    private static final class Jump {
        final String label;final int end,next,depth;
        Jump(String label,int end,int next,int depth){this.label=label;this.end=end;this.next=next;this.depth=depth;}
    }
    private static final class Clause {
        final JsNode test;final int entry;final List<JsNode> body=new ArrayList<>();
        Clause(JsNode test,int entry){this.test=test;this.entry=entry;}
    }
}
