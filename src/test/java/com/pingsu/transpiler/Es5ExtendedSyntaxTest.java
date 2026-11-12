package com.pingsu.transpiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class Es5ExtendedSyntaxTest {
    @TempDir Path directory;
    private String compile(String source) throws Exception {
        TranspileResult result=new TypeScriptTranspiler(JavaScriptTarget.ES5).transpile("extended.ts",source);
        assertTrue(result.successful(),()->result.diagnostics()+"\n"+source);
        new JavaScriptRuntime(directory).syntax(JavaScriptTarget.ES5,result.javaScript());
        return result.javaScript();
    }
    private void equivalent(String source) throws Exception {
        String output=compile(source);JavaScriptRuntime runtime=new JavaScriptRuntime(directory);
        assertEquals(runtime.run(source,"script"),runtime.run(output,"script"),output);
    }
    private void expected(String expected,String source) throws Exception {
        assertEquals(expected,new JavaScriptRuntime(directory).run(compile(source),"script"));
    }
    @Test void generatorsResumeSendThrowReturnAndDelegate() throws Exception {
        equivalent("""
            function* inner(){yield 2;return 3;}
            function* g(x){const first=yield x;try{yield first+1;return yield* inner();}catch(e){yield e.message;return 7;}finally{console.log('finally');}}
            const a=g(1);console.log(JSON.stringify(a.next(99)),JSON.stringify(a.next(4)),JSON.stringify(a.next()),JSON.stringify(a.next()),JSON.stringify(a.next()));
            const b=g(5);b.next();b.next(1);console.log(JSON.stringify(b.throw(new Error('caught'))),JSON.stringify(b.next()));
            const c=g(6);c.next();c.next(3);console.log(JSON.stringify(c.return(10)),JSON.stringify(c.next()));
            """);
    }
    @Test void generatorExpressionsPreserveReferencesAndEvaluationOrder() throws Exception {
        equivalent("""
            const events=[];const o={x:3,get fn(){events.push('get');return function(a,b){events.push(this.x);return a+b;};}};
            function side(){events.push('left');return 4;}
            function* g(){const a=side()+(yield 2);const b=o.fn(side(),yield a);o.x+=(yield b);return [a,b,o.x,false&&(yield 99),true?yield 7:yield 8];}
            const it=g();console.log(JSON.stringify(it.next()),JSON.stringify(it.next(5)),JSON.stringify(it.next(6)),JSON.stringify(it.next(2)),JSON.stringify(it.next(10)),events.join(','));
            """);
    }
    @Test void generatorLoopsSwitchAndLabelsKeepControlFlow() throws Exception {
        equivalent("""
            function* g(){outer:for(let i=0;i<4;i++){try{if(i===1)continue outer;switch(i){case 0:yield 'zero';break;case 2:yield 'two';default:yield i;}if(i===3)break outer;}finally{yield 'f'+i;}}let j=0;do{yield j++;}while(j<2);while(j<4){yield j++;}return 9;}
            const i=g();let s;do{s=i.next();console.log(JSON.stringify(s));}while(!s.done);
            """);
    }
    @Test void generatorFinallyCanSuspendAndOverrideAbruptCompletions() throws Exception {
        equivalent("""
            function* g(){try{try{yield 1;throw 'body';}catch(e){yield e;return 3;}finally{yield 4;}}finally{yield 5;}}
            const a=g();console.log(JSON.stringify(a.next()),JSON.stringify(a.return(8)),JSON.stringify(a.next()),JSON.stringify(a.next()));
            const b=g();console.log(JSON.stringify(b.next()),JSON.stringify(b.throw('injected')),JSON.stringify(b.next()),JSON.stringify(b.next()),JSON.stringify(b.next()));
            function* h(){try{yield 1;}finally{return 12;}}const c=h();c.next();console.log(JSON.stringify(c.return(9)));
            """);
    }
    @Test void generatorDelegatesThrowReturnAndChecksIteratorResults() throws Exception {
        equivalent("""
            const delegate={[Symbol.iterator](){return {next(v){return {value:v||2,done:false};},return(v){console.log('return',v);return {value:v+1,done:true};},throw(e){return {value:'handled'+e,done:true};}};}};
            function* g(){try{return yield* delegate;}finally{console.log('closed');}}
            const a=g();console.log(JSON.stringify(a.next()),JSON.stringify(a.return(7)));
            const b=g();console.log(JSON.stringify(b.next()),JSON.stringify(b.throw('x')));
            function* invalid(){yield* {[Symbol.iterator](){return {next(){return 1;}};}};}try{invalid().next();}catch(e){console.log(e.name);}
            """);
    }
    @Test void generatorBindingsParametersThisAndArgumentsSurviveSuspension() throws Exception {
        equivalent("""
            let calls=0;function* g(a=++calls){const read=()=>this.x+arguments[0];yield a;yield read();return a;}
            const a=g.call({x:4},3),b=g.call({x:5});console.log('calls',calls);console.log(JSON.stringify(a.next()),JSON.stringify(a.next()),JSON.stringify(b.next()));
            function* closures(){const reads=[];for(let i=0;i<3;i++){reads.push(()=>i);yield i;}return reads.map(f=>f()).join(',');}
            const c=closures();c.next();c.next();c.next();console.log(JSON.stringify(c.next()));
            """);
    }
    @Test void generatorInitialCompletionAndReentrancy() throws Exception {
        equivalent("""
            function* g(){console.log('started');yield 1;try{it.next();}catch(e){yield e.name;}}
            const a=g();console.log(JSON.stringify(a.return(4)));try{g().throw('early');}catch(e){console.log(e);}
            const it=g();console.log(JSON.stringify(it.next()),JSON.stringify(it.next()),JSON.stringify(it.next()));
            """);
    }
    @Test void asyncAwaitBranchesExceptionsAndMethods() throws Exception {
        equivalent("""
            async function run(){const x=await Promise.resolve(3);try{await Promise.reject('bad');}catch(e){console.log(e);}finally{console.log(await Promise.resolve('finally'));}return x+1;}
            const object={x:7,async read(v){return this.x+await Promise.resolve(v);}};
            Promise.all([run(),object.read(2)]).then(v=>console.log(v.join(',')));
            """);
    }
    @Test void asyncGeneratorsAndForAwaitComposeWithEs5Loops() throws Exception {
        equivalent("""
            async function* items(){try{yield await Promise.resolve(2);yield* [3,4];}finally{console.log('closed');}}
            async function run(){let total=0;for await(const x of items()){total+=x;if(total>4)break;}return total;}
            run().then(x=>console.log(x));
            """);
    }
    @Test void taggedTemplatesPreserveIdentityRawReceiverAndFreezing() throws Exception {
        equivalent("""
            const seen=[];const o={x:4,tag(s,v){seen.push(s);console.log(this.x,s[0],s.raw[0],v,Object.isFrozen(s),Object.isFrozen(s.raw),Object.keys(s).join(','));return s;}};
            function site(v){return o.tag`a\n${v}z`;}
            const a=site(1),b=site(2);const c=o.tag`a\n${3}z`;console.log(a===b,a===c);
            function factory(){return function(){return (s=>s)`x`;};}console.log(factory()()===factory()());
            """);
    }
    @Test void taggedInvalidEscapesGiveUndefinedCookedValues() throws Exception {
        equivalent("function tag(s){console.log(s[0]===undefined,s.raw[0]);}tag`\\u{110000}`;tag`\\xZZ`;tag`\\8`;tag`\\01`;");
    }
    @Test void staticBlocksKeepOrderScopeThisAndSuper() throws Exception {
        equivalent("""
            const log=[];class B {static x=4;static read(){return this.x;}}
            class C extends B {static a=(log.push('a'),1);static{let x=2;this.x=super.read()+x;log.push(this.x);}static b=(log.push('b'),3);static{let x=5;log.push(x);}}
            console.log(log.join(','),C.a,C.b,C.x);
            """);
    }
    @Test void bigintKeepsLargeValuesRadicesAndOperators() throws Exception {
        equivalent("console.log(String(900719925474099312345n+2n),String(0xffn*0b11n),String(0o77n-1n),typeof 1n,1_000n===1000n);");
    }
    @Test void commonJsAndAmbientDeclarationsEraseAndExecute() throws Exception {
        expected("base 3", """
            import path = require('node:path');
            import type Missing = require('missing');
            declare global {interface Window {value:number;} var globalValue:number;}
            export as namespace Library;
            const value:number=3;export = {name:path.basename('/a/base'),value};
            console.log(module.exports.name,module.exports.value);
            """);
    }
    @Test void autoAccessorsKeepDescriptorsBrandAndInitializationOrder() throws Exception {
        expected("3 7 false false false\n8 10\nTypeError", """
            let count=0;class Box {accessor [++count===1?'value':'bad']:number=3;static accessor total:number=7;}
            const b=new Box();const d=Object.getOwnPropertyDescriptor(Box.prototype,'value');console.log(b.value,Box.total,b.hasOwnProperty('value'),d.enumerable,Object.keys(b).length>0);
            b.value=8;Box.total=10;console.log(b.value,Box.total);try{d.get.call({});}catch(e){console.log(e.name);}
            """);
    }
    @Test void usingDisposesReverseOrderOnReturnAndFailedInitialization() throws Exception {
        expected("body\nb\na\n4\na\nfail", """
            function resource(name){return {[Symbol.dispose](){console.log(name);}};}
            function run(){using a=resource('a'),b=resource('b');console.log('body');return 4;}console.log(run());
            try{using a=resource('a');using b=(()=>{throw 'fail';})();}catch(e){console.log(e);}
            """);
    }
    @Test void usingSuppressedErrorsAndGeneratorClose() throws Exception {
        expected("SuppressedError outer inner\n1\ndispose\n9", """
            try{using value={[Symbol.dispose](){throw 'outer';}};throw 'inner';}catch(e){console.log(e.name,e.error,e.suppressed);}
            function* g(){using value={[Symbol.dispose](){console.log('dispose');}};yield 1;}const it=g();console.log(it.next().value);console.log(it.return(9).value);
            """);
    }
    @Test void awaitUsingAwaitsDisposalAndFallbackAndNull() throws Exception {
        expected("body\nasync\nsync\n4", """
            async function run(){await using a={[Symbol.dispose](){console.log('sync');}};await using b={[Symbol.asyncDispose](){return Promise.resolve().then(()=>console.log('async'));}};await using none=null;console.log('body');return 4;}
            run().then(v=>console.log(v));
            """);
    }
    @Test void generatorCatchClosuresAndNestedTryRegionsRemainDistinct() throws Exception {
        equivalent("""
            function* g(){const reads=[];for(let i=0;i<3;i++){try{throw i;}catch(e){reads.push(()=>e);yield e;}}try{yield 9;}finally{try{throw 'cleanup';}catch(e){yield e;}}return reads.map(f=>f()).join(',');}
            const it=g();let s;do{s=it.next();console.log(JSON.stringify(s));}while(!s.done);
            """);
    }
    @Test void generatorMethodsKeepSuperAndThis() throws Exception {
        equivalent("""
            class B {read(){return this.x;}}class C extends B {x=4;*values(){yield super.read();return this.x+1;}}
            const it=new C().values();console.log(JSON.stringify(it.next()),JSON.stringify(it.next()));
            """);
    }
    @Test void asyncMethodsAndArrowsKeepSuperAndArguments() throws Exception {
        equivalent("""
            class B {read(){return this.x;}}class C extends B {x=4;async read(v){const f=async()=>super.read()+await Promise.resolve(arguments[0]);return await f();}}
            new C().read(3).then(v=>console.log(v));
            """);
    }
    @Test void bigintPowersConvertOperandsAndRejectMixedAndNegativeExponents() throws Exception {
        equivalent("""
            let a=3n;a**=4n;console.log(String(a),String(2n**70n),String(0n**0n),2**3);
            const events=[];const x={[Symbol.toPrimitive](hint){events.push(hint);return 3n;}};console.log(String(x**2n),events.join(','));
            for(const pair of [[1n,2],[2n,-1n]])try{console.log(pair[0]**pair[1]);}catch(e){console.log(e.name);}
            """);
    }
    @Test void usingInLoopsClosesEachIterationAndHonorsContinueBreak() throws Exception {
        expected("body0\nclose0\nbody1\nclose1", """
            const values=[0,1,2].map(i=>({i,[Symbol.dispose](){console.log('close'+i);}}));
            for(using value of values){console.log('body'+value.i);if(value.i===0)continue;break;}
            """);
    }
    @Test void awaitUsingInForAwaitClosesBeforeIteratorAdvance() throws Exception {
        expected("body0\nclose0\nbody1\nclose1\nend", """
            const values=[0,1].map(i=>({i,[Symbol.asyncDispose](){return Promise.resolve().then(()=>console.log('close'+i));}}));
            async function run(){for await(await using value of values){console.log('body'+value.i);}}run().then(()=>console.log('end'));
            """);
    }
    @Test void usingInSwitchSharesOneDisposalScope() throws Exception {
        expected("body\nb\na", """
            function resource(name){return {[Symbol.dispose](){console.log(name);}};}
            switch(1){case 1:using a=resource('a');case 2:using b=resource('b');console.log('body');break;}
            """);
    }
    @Test void taggedTemplatesKeepOptionalReceiverAndNestedTemplateRaw() throws Exception {
        equivalent("""
            const o={x:3,tag(s,...v){console.log(this.x,s.raw.join('|'),v.join(','));}};(o?.tag)`x${`inner${2}`}z`;
            function tag(s){console.log(s[0],s.raw[0]);}tag`\\8`;tag`\0`;
            """);
    }
    @Test void autoAccessorDerivedInstancesAndClassFactoriesHaveIndependentStorage() throws Exception {
        expected("5 6 9 1 1\n10\nTypeError", """
            function make(value){return class {accessor x=value;static accessor count=1;};}const A=make(5),B=make(6);class D extends A {}
            const a=new A(),b=new B(),d=new D();d.x=9;console.log(a.x,b.x,d.x,A.count,B.count);
            Object.getOwnPropertyDescriptor(A.prototype,'x').set.call(a,10);console.log(a.x);try{console.log(D.count);}catch(e){console.log(e.name);}
            """);
    }
    @Test void commonJsExportEqualsErasesTypesInsideExpression() throws Exception {
        expected("4", "const n:number=4;export = (n as number);console.log(module.exports);");
    }

    @Test void generatorSwitchEmptyClausesAndCommentedFinally() throws Exception {
        equivalent("""
            function* g(x){try{switch(x){default:/*case*/case 1:yield 'one';case 2:yield 'two';break;case 3:yield 'three';defaultLabel:break;}}/* catch */finally{yield 'end';}}
            for(const x of [1,2,4]){const it=g(x);let s;do{s=it.next();console.log(JSON.stringify(s));}while(!s.done);}
            """);
    }
    @Test void taggedSuperAndInterpolationCommentsKeepReceiverAndRawText() throws Exception {
        equivalent("""
            class B {tag(s,x){console.log(this.value,s.raw.join('|'),x);}}class C extends B {value=5;run(){return super.tag`left${/* ${ */ 3 /* } */}right`;}}
            new C().run();console.log(`left${/* ${ */ 3 /* } */}right`);
            """);
    }
    @Test void generatorDefaultsRunAtCallButConstructionIsRejected() throws Exception {
        equivalent("""
            let calls=0;function* g(x=++calls){yield x;}try{new g();}catch(e){console.log(e.name,calls);}const it=g();console.log(calls,it.next().value);
            """);
    }
    @Test void simpleAsyncNeedsPromiseButNotReflectOrSymbol() throws Exception {
        String output=compile("async function run(){return await Promise.resolve(4);}run().then(v=>console.log(v));");
        assertEquals("4",new JavaScriptRuntime(directory).run("Reflect=void 0;Symbol=void 0;"+output,"script"));
    }
    @Test void commonJsTypeOnlyAndUnusedImportsDoNotLoadAndAliasesResolve() throws Exception {
        expected("3 true", """
            import Unused = require('not-installed');import OnlyType = require('also-missing');
            let value:OnlyType;namespace N {export const value=3;}import Alias=N.value;
            console.log(Alias,(function(){return this===undefined;})());export = Alias;
            """);
    }
    @Test void usingRemainsAContextualIdentifier() throws Exception {
        equivalent("var using=3,x=0;using\nx=5;function f(){return using;}console.log(f(),x);");
    }
    @Test void newHelpersAvoidCollisionsAndConcurrentSessionsStayIsolated() throws Exception {
        String source="var $tl$generator$0=7,$tl$template$0=8;function* g(){yield 2;}console.log(g().next().value,$tl$generator$0,$tl$template$0);";
        String expected=compile(source);
        TypeScriptTranspiler compiler=new TypeScriptTranspiler(JavaScriptTarget.ES5);
        java.util.concurrent.ExecutorService executor=java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            java.util.List<java.util.concurrent.Callable<String>> calls=new java.util.ArrayList<>();
            for(int i=0;i<12;i++)calls.add(()->{TranspileResult result=compiler.transpile("extended.ts",source);assertTrue(result.successful(),result.diagnostics().toString());return result.javaScript();});
            for(java.util.concurrent.Future<String> future:executor.invokeAll(calls))assertEquals(expected,future.get());
        } finally {executor.shutdownNow();}
    }

    @Test void ambientCommonJsAugmentationsAreErasedWithoutLoadingModules() throws Exception {
        expected("ok", """
            declare module 'plugin' {import path = require('missing');export = path;}
            declare global {interface Plugin {name:string;}}
            export as namespace Plugin;console.log('ok');
            """);
    }
    @Test void commonJsImportNamedTypeRemainsAValueBinding() throws Exception {
        expected("base", "import type = require('node:path');console.log(type.basename('/base'));");
    }

    @Test void generatorComputedAssignmentKeysRetainNativeReadWriteCoercionOrder() throws Exception {
        equivalent("""
            const events=[];const symbol=Symbol('key');const key={[Symbol.toPrimitive](hint){events.push(hint);return symbol;}};const object={[symbol]:2};
            function* g(){object[key]=yield 1;object[key]+=yield 2;return object[symbol];}
            const it=g();console.log(JSON.stringify(it.next()),events.join(','));console.log(JSON.stringify(it.next(3)),events.join(','));console.log(JSON.stringify(it.next(4)),events.join(','));
            """);
    }

    @Test void privateAutoAccessorsInstallBrandsBeforeFieldsAndKeepBackingTdz() throws Exception {
        expected("true TypeError 3\n7 4 0\nTypeError", """
            class C {brand=#x in this;early=(()=>{try{return this.#x;}catch(e){return e.name;}})();accessor #x:number=3;static accessor #count=4;
              read(){return this.#x;}write(v){this.#x=v;}static count(){return this.#count;}}
            const c=new C();console.log(c.brand,c.early,c.read());c.write(7);console.log(c.read(),C.count(),Object.getOwnPropertySymbols(C.prototype).length);
            try{C.prototype.read.call({});}catch(e){console.log(e.name);}
            """);
    }
    @Test void privateGetterSetterSuperAndFunctionCallsKeepTheirHomeAndReceiver() throws Exception {
        equivalent("""
            class Base {get value(){return this.n;}}class C extends Base {n=2;get #x(){return super.value;}set #x(v){this.n=v;}
              get #fn(){return function(){return this.n;};}read(){this.#x+=3;return [this.#x,this.#fn()];}}
            const c=new C();console.log(c.read().join(','),Object.getOwnPropertySymbols(C.prototype).length);
            """);
    }

    @Test void autoAccessorPipelineWorksAcrossAllTargets() throws Exception {
        String source="class C {accessor #x=3;accessor value=4;static{console.log(#s in this);}static accessor #s=5;read(){return this.#x+this.value;}static read(){return this.#s;}}console.log(new C().read(),C.read());";
        JavaScriptRuntime runtime=new JavaScriptRuntime(directory);
        for(JavaScriptTarget target:JavaScriptTarget.values()) {
            TranspileResult result=new TypeScriptTranspiler(target).transpile("accessors.ts",source);
            assertTrue(result.successful(),()->target+":"+result.diagnostics());
            runtime.syntax(target==JavaScriptTarget.PRESERVE?2022:target==JavaScriptTarget.ES5?5:target==JavaScriptTarget.ES6?2015:2021,"script",result.javaScript());
            assertEquals("true\n7 5",runtime.run(result.javaScript(),"script"));
        }
    }

}
