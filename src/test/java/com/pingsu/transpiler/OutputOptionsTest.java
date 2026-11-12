package com.pingsu.transpiler;
import com.pingsu.transpiler.internal.emit.FunctionNames;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class OutputOptionsTest {
    @TempDir Path temporary;
    private String compile(TranspileOptions options,String source){TranspileResult r=new TypeScriptTranspiler(options).transpile("input.tsx",source);assertTrue(r.successful(),()->r.diagnostics().toString());return r.javaScript();}
    @Test void presetsMergeBeforeExplicitOverridesRegardlessOfCallOrder(){
        TranspileOptions o=TranspileOptions.builder().bigInt(BigIntMode.ASSUME_NATIVE).preset(OutputPreset.KUBEJS_RHINO_2001_2_3_BUILD_6).build();
        assertEquals(BigIntMode.ASSUME_NATIVE,o.bigInt());assertEquals(JavaScriptTarget.ES5,o.target());assertEquals(LexicalMode.STRICT,o.lexicalMode());
        assertEquals(LexicalMode.LOOSE,o.toBuilder().lexicalMode(LexicalMode.LOOSE).build().lexicalMode());assertEquals(LexicalMode.STRICT,o.lexicalMode());
        assertThrows(IllegalArgumentException.class,()->o.toBuilder().jsx(JsxOptions.preserve()).build());
    }
    @Test void detailedFailureKeepsBaseContractAndOriginalCoordinates(){
        TranspileReport r=new TypeScriptTranspiler(TranspileOptions.builder().bigInt(BigIntMode.REJECT).diagnostics(DiagnosticMode.COLLECT).debugArtifact(DebugArtifactMode.LAST_VALID_STAGE).build()).transpileDetailed("example.ts","\nconst a=1n;\nconst b=2n;");
        assertFalse(r.result().successful());assertEquals("",r.result().javaScript());assertEquals(2,r.result().diagnostics().size());assertEquals(2,r.result().diagnostics().get(0).line());assertTrue(r.debugArtifact().isPresent());assertEquals(MediaType.TS,r.debugArtifact().get().mediaType());
    }
    @Test void jsxPreserveErasesTypesWithoutInventingReact(){
        String s=compile(TranspileOptions.builder().jsx(JsxOptions.preserve()).build(),"import {Box} from 'ui'; const v=<Box<string> value={(1 as number)}/>;");
        assertTrue(s.contains("<Box"));assertFalse(s.contains("<string>"));assertFalse(s.contains("as number"));assertTrue(s.contains("import {Box}"));assertFalse(s.contains("React"));
        assertTrue(compile(TranspileOptions.builder().jsx(JsxOptions.classic("h","Fragment")).build(),"const a=<><div/></>;").contains("h(Fragment"));
    }
    @Test void explicitMediaTypeAndScriptPolicy(){
        assertFalse(new TypeScriptTranspiler(TranspileOptions.builder().mediaType(MediaType.JS).build()).transpile("x.ts","const a:number=1;").successful());
        assertTrue(new TypeScriptTranspiler(TranspileOptions.builder().mediaType(MediaType.JSX).build()).transpile("x.txt","const a=<div/>;").successful());
        assertFalse(new TypeScriptTranspiler(TranspileOptions.builder().module(ModuleKind.SCRIPT).build()).transpile("x.ts","import type {A} from 'a';").successful());
    }
    @Test void looseKeepsScopesAndLoopCapturesWithSmallerOutput() throws Exception {
        TranspileOptions loose=TranspileOptions.builder().target(JavaScriptTarget.ES5).lexicalMode(LexicalMode.LOOSE).build();
        String tiny=compile(loose,"const a=1;");assertFalse(tiny.contains("defineProperty"));assertTrue(tiny.length()<150,tiny);
        String source="const f=[];for(let i=0;i<3;i++){let n=i*2;f.push(()=>[i,n]);}let x=1;{let x=2;console.log(x);}console.log(x,JSON.stringify(f.map(g=>g())));";
        JavaScriptRuntime runtime=new JavaScriptRuntime(temporary);assertEquals(runtime.run(source,"script"),runtime.run(compile(loose,source),"script"));
        assertFalse(new TypeScriptTranspiler(loose).transpileDetailed("x.ts","const a=1;").notices().isEmpty());
    }
    @Test void hoistingPreservesControlFlowAndDirectives() throws Exception {
        String source="function go(){'use strict';var n=0,f=[];outer:for(let j=0;j<2;j++){if(j===0)for(let i=(n++,0);i<2;i++){f.push(()=>i);continue outer;}for(var a=(n++,1),b=a+1;a<2;a++)n+=b;}return [n,f[0](),this===undefined];}console.log(JSON.stringify(go()));";
        JavaScriptRuntime runtime=new JavaScriptRuntime(temporary);String s=compile(TranspileOptions.builder().preset(OutputPreset.KUBEJS_RHINO_2001_2_3_BUILD_6).build(),source);
        runtime.syntax(JavaScriptTarget.ES5,s);assertEquals(runtime.run(source,"script"),runtime.run(s,"script"));
    }
    @Test void namingDescriptorMatrixAndBusinessExceptions() throws Exception {
        String naming=FunctionNames.statement("v","'new'",FunctionNameMode.BEST_EFFORT);
        String code="function name(v){"+naming+"return Object.getOwnPropertyDescriptor(v,'name');}var a={},b={},c={},d={},e={};Object.defineProperty(b,'name',{value:'old',writable:true});Object.defineProperty(c,'name',{value:'old'});Object.defineProperty(d,'name',{get:function(){throw new Error('must not read');}});Object.preventExtensions(e);console.log(name(a).value,name(b).value,name(c).value,!!name(d).get,name(e));var f={};Object.defineProperty(f,'name',{value:'old',writable:true,configurable:true});console.log(name(f).value);try{name(new Proxy({},{getOwnPropertyDescriptor(){throw new Error('trap')}}));}catch(e){console.log(e.message);}";
        assertEquals("new new old true undefined\nnew\ntrap",new JavaScriptRuntime(temporary).run(code,"script"));
    }
    @Test void resourceTypeImportNoLongerMovesExportInsideTry(){
        TranspileResult r=new TypeScriptTranspiler(JavaScriptTarget.ES6).transpile("x.ts","import type {A} from 'a'; using r=make();");assertTrue(r.successful(),()->r.diagnostics().toString());
    }
    @Test void commentPoliciesPreserveAsiAndOpaqueText() throws Exception {
        String source="/*! license */ /*gone*/ function f(){return /*\n*/ 1;}console.log(f(),`/*raw*/`,/a\\/b/.test('a/b'));";
        JavaScriptRuntime runtime=new JavaScriptRuntime(temporary);
        for(CommentMode c:CommentMode.values())for(OutputFormat f:OutputFormat.values()) {
            String s=compile(TranspileOptions.builder().comments(c).format(f).build(),source);
            assertEquals(runtime.run(source,"script"),runtime.run(s,"script"));
            if(c!=CommentMode.ALL)assertFalse(s.contains("gone"));if(c==CommentMode.LEGAL)assertTrue(s.contains("license"));
        }
    }
    @Test void immutableTranspilerCanBeSharedConcurrently() throws Exception {
        TypeScriptTranspiler t=new TypeScriptTranspiler(TranspileOptions.builder().preset(OutputPreset.KUBEJS_RHINO_2001_2_3_BUILD_6).build());
        ExecutorService pool=Executors.newFixedThreadPool(4);try{List<Future<String>> results=new ArrayList<>();for(int i=0;i<12;i++)results.add(pool.submit(()->t.transpile("x.ts","for(let i=0;i<3;i++){}").javaScript()));String first=results.get(0).get();for(Future<String> r:results)assertEquals(first,r.get());}finally{pool.shutdownNow();}
    }
    @Test void explicitTsxSurvivesNestedEnumAndDecoratorPipelines(){
        String source="function dec(v){return function(C){return C;};}@dec(<Box<string> value={1 as number}/>) class C{} enum E{A=(<Box<string>/> as any)} const x=<Box<string>/>;";
        TranspileResult r=new TypeScriptTranspiler(TranspileOptions.builder().mediaType(MediaType.TSX).jsx(JsxOptions.preserve()).build()).transpile("wrong.txt",source);
        assertTrue(r.successful(),()->r.diagnostics().toString());assertTrue(r.javaScript().contains("<Box"));assertFalse(r.javaScript().contains("<string>"));assertFalse(r.javaScript().contains("React"));
        assertFalse(new TypeScriptTranspiler(TranspileOptions.builder().mediaType(MediaType.TS).build()).transpile("x.tsx","const x=<div/>;").successful());
    }
    @Test void mtsAndCtsRejectAmbiguousTypeSyntax(){
        for(MediaType type:new MediaType[]{MediaType.MTS,MediaType.CTS}){
            TypeScriptTranspiler t=new TypeScriptTranspiler(TranspileOptions.builder().mediaType(type).build());
            assertFalse(t.transpile("x.ts","const x=<number>1;").successful());assertFalse(t.transpile("x.ts","const f=<T>(x:T)=>x;").successful());
            assertTrue(t.transpile("x.ts","const f=<T,>(x:T)=>x;").successful());
        }
    }
    @Test void commentsAndFormattingHandleTemplateExpressionsAndJsxText(){
        String s=compile(TranspileOptions.builder().jsx(JsxOptions.preserve()).comments(CommentMode.NONE).format(OutputFormat.COMPACT).build(),"const x=<div>  raw text  { /*gone*/ `raw  ${/*gone*/ 1}` }</div>;");
        assertFalse(s.contains("gone"));assertTrue(s.contains("  raw text  "));assertTrue(s.contains("raw  ${"));
    }

    @Test void namingPolicyDoesNotOverwriteStaticNameMethodsOrAccessors()throws Exception{
        String source="function dec(C){return C;}const X=class{#x=1;static name(){return 'method';}read(){return this.#x;}};@dec class D{static get name(){return 'getter';}}console.log(X.name(),D.name,new X().read());";
        for(JavaScriptTarget target:new JavaScriptTarget[]{JavaScriptTarget.ES5,JavaScriptTarget.ES2021}){
            String code=compile(TranspileOptions.builder().target(target).functionNames(FunctionNameMode.BEST_EFFORT).decorators(DecoratorMode.LEGACY).build(),source);
            assertEquals("method getter 1",new JavaScriptRuntime(temporary).run(code,"script"));
        }
    }

    @Test void compactUnicodeTokenBoundariesDoNotDependOnHostJdkUnicodeVersion()throws Exception{
        String code=compile(TranspileOptions.builder().format(OutputFormat.COMPACT).build(),"var \u1C90=1;console.log(\u1C90);");
        assertTrue(code.contains("var \u1C90"));assertEquals("1",new JavaScriptRuntime(temporary).run(code,"script"));
    }

}
