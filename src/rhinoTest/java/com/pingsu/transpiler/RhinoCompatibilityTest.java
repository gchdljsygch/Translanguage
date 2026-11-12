package com.pingsu.transpiler;
import dev.latvian.mods.rhino.Context;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RhinoCompatibilityTest {
    private Object run(String code){Context cx=Context.enter();return cx.evaluateString(cx.initStandardObjects(),code,"issue1.js",1,null);}
    private String output(String code,DecoratorMode decorators){
        if(Boolean.getBoolean("translanguage.rhino.java8"))assertTrue(TypeScriptTranspiler.class.getProtectionDomain().getCodeSource().getLocation().getPath().endsWith("-java8.jar"));
        TranspileResult result=new TypeScriptTranspiler(TranspileOptions.builder().preset(OutputPreset.KUBEJS_RHINO_2001_2_3_BUILD_6).decorators(decorators).build()).transpile("issue1.ts",code);
        assertTrue(result.successful(),()->result.diagnostics().toString());return result.javaScript()+"\nresult;";
    }
    @Test void nativeEngineReproducesIssue(){
        assertThrows(RuntimeException.class,()->run("for(var a=1,b=a+1;a<2;a++){}"));
        assertThrows(RuntimeException.class,()->run("function A(){}Object.defineProperty(A,'name',{value:'A',configurable:true});"));
    }
    @Test void presetFixesLoopsIncludingUserWrittenVar(){
        assertEquals(2.0,((Number)run(output("var f=[];for(let i=0;i<3;i++)f.push(function(){return i;});var result=f[0]()+f[2]();",DecoratorMode.STANDARD))).doubleValue());
        assertEquals(3.0,((Number)run(output("var result;for(var a=1,b=a+1;a<2;a++){result=a+b;}result;",DecoratorMode.STANDARD))).doubleValue());
    }
    @Test void classesAndLegacyDecoratorsExecute(){
        assertEquals(7.0,((Number)run(output("class A{constructor(v:number){this.v=v;}m(){return this.v;}}var result=new A(7).m();",DecoratorMode.STANDARD))).doubleValue());
        assertEquals(9.0,((Number)run(output("function dec(C){return C;} @dec class D{x=9;} var result=new D().x;",DecoratorMode.LEGACY))).doubleValue());
    }
    @Test void standardDecoratorsAnonymousClassesAndControlFlowExecute(){
        assertEquals(8.0,((Number)run(output("function dec(C,context){return class extends C{read(){return super.read()+1;}};} @dec class D{read(){return 7;}}var result=new D().read();",DecoratorMode.STANDARD))).doubleValue());
        assertEquals(4.0,((Number)run(output("var Box=class{value=4;};var result=new Box().value;",DecoratorMode.STANDARD))).doubleValue());
        assertEquals(4.0,((Number)run(output("function f(){'use strict';var n=0;outer:for(let i=0;i<3;i++){for(let j=0;j<2;j++){n++;if(i===1)continue outer;if(i===2)return n;}}}var result=f();",DecoratorMode.STANDARD))).doubleValue());
        assertEquals(3.0,((Number)run(output("var result=0;for(var k/* separator */in {a:1,b:2})result+=({a:1,b:2})[k];",DecoratorMode.STANDARD))).doubleValue());
    }
    @Test void recordReproducibleOutputMetrics() throws Exception {
        String[] sources={"const a=1;","var f=[];for(let i=0;i<3;i++)f.push(()=>i);","class A{x=1;read(){return this.x;}}"};
        StringBuilder rows=new StringBuilder("fixture\tlexical\tformat\tutf8Bytes\thelperFunctions\trhinoCompileNanosMedian\n");
        for(int fixture=0;fixture<sources.length;fixture++)for(LexicalMode lexical:LexicalMode.values())for(OutputFormat format:new OutputFormat[]{OutputFormat.READABLE,OutputFormat.COMPACT}){
            TranspileOptions options=TranspileOptions.builder().preset(OutputPreset.KUBEJS_RHINO_2001_2_3_BUILD_6).lexicalMode(lexical).format(format).comments(CommentMode.NONE).build();
            TranspileResult compiled=new TypeScriptTranspiler(options).transpile("fixture.ts",sources[fixture]);assertTrue(compiled.successful(),()->compiled.diagnostics().toString());
            String text=compiled.javaScript();Context context=Context.enter();long[] times=new long[7];
            for(int i=0;i<3;i++)context.compileString(text,"metric.js",1,null);
            for(int i=0;i<times.length;i++){long start=System.nanoTime();context.compileString(text,"metric.js",1,null);times[i]=System.nanoTime()-start;}java.util.Arrays.sort(times);
            int helpers=0;java.util.regex.Matcher functions=java.util.regex.Pattern.compile("function \\$tl\\$").matcher(text);while(functions.find())helpers++;
            rows.append(fixture).append('\t').append(lexical).append('\t').append(format).append('\t').append(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).append('\t').append(helpers).append('\t').append(times[times.length/2]).append('\n');
        }
        java.nio.file.Path file=java.nio.file.Paths.get("build/reports/output-options/"+(Boolean.getBoolean("translanguage.rhino.java8")?"rhino-java8.tsv":"rhino.tsv"));java.nio.file.Files.createDirectories(file.getParent());java.nio.file.Files.writeString(file,rows,java.nio.charset.StandardCharsets.UTF_8);
    }

}
