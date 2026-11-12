package com.pingsu.transpiler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;
class CommonJsOptionsTest {
    @TempDir Path temporary;
    String compile(String source){return compile(source,JavaScriptTarget.ES5);}
    String compile(String source,JavaScriptTarget target){
        TranspileResult r=new TypeScriptTranspiler(TranspileOptions.builder().target(target).module(ModuleKind.COMMONJS).build()).transpile("module.ts",source);
        assertTrue(r.successful(),()->r.diagnostics()+"\n"+source);return r.javaScript();
    }
    void module(String name,String source)throws Exception{Files.writeString(temporary.resolve(name+".cjs"),compile(source));}
    @Test void importsAndExportsStayLiveAndCallsKeepUndefinedReceiver()throws Exception{
        module("a","export let n=1;export function inc(){n++;}export default function check(){return this===undefined;}");
        module("b","import check,{n,inc} from './a.cjs';export function read(){inc();return [n,check()];}export {n};");
        String main="const a=require('./a.cjs'),b=require('./b.cjs');console.log(JSON.stringify(b.read()),a.n,b.n);";
        assertEquals("[2,true] 2 2",new JavaScriptRuntime(temporary).run(main,"script"));
    }
    @Test void cyclicFunctionExportsAreAvailableBeforeDependencyEvaluation()throws Exception{
        module("a","import {read} from './b.cjs';export function value(){return 4;}export const result=read();");
        module("b","import {value} from './a.cjs';export function read(){return value()+1;}");
        assertEquals("5",new JavaScriptRuntime(temporary).run("console.log(require('./a.cjs').result);","script"));
    }
    @Test void defaultInteropNamespaceReexportsAndLocalShadowing()throws Exception{
        Files.writeString(temporary.resolve("raw.cjs"),"module.exports={v:7};");
        module("a","import obj from './raw.cjs';export let x=obj.v;export function inc(){x++;}");
        module("b","export {x as value,inc} from './a.cjs';export * as ns from './a.cjs';export * from './a.cjs';");
        module("c","import {x} from './a.cjs';export const object={x};export function f(x){return x;}export const require=2,exports=3,module=4;");
        assertEquals("8 8 8 7 9 2 3 4",new JavaScriptRuntime(temporary).run("const b=require('./b.cjs'),c=require('./c.cjs');b.inc();console.log(b.value,b.ns.x,b.x,c.object.x,c.f(9),c.require,c.exports,c.module);","script"));
    }
    @Test void staticDependenciesPreserveSourceOrder()throws Exception{
        Files.writeString(temporary.resolve("a.cjs"),"console.log('a');exports.a=1;");Files.writeString(temporary.resolve("b.cjs"),"console.log('b');");
        module("order","export {a} from './a.cjs';import './b.cjs';console.log('body');");
        assertEquals("a\nb\nbody",new JavaScriptRuntime(temporary).run("require('./order.cjs');","script"));
    }
    @Test void resourceAndModuleScopesCooperate()throws Exception{
        String source="export let value=0;using resource={[Symbol.dispose](){value=9;}};value=3;";
        Files.writeString(temporary.resolve("resource.cjs"),compile(source,JavaScriptTarget.ES6));
        assertEquals("9",new JavaScriptRuntime(temporary).run("console.log(require('./resource.cjs').value);","script"));
    }
    @Test void unsupportedFormsAreReportedBeforeLowering(){
        for(String source:new String[]{"await f();export {};","const x=import('a');","console.log(import.meta);"}) {
            TranspileResult r=new TypeScriptTranspiler(TranspileOptions.builder().module(ModuleKind.COMMONJS).build()).transpile("x.ts",source);
            assertFalse(r.successful());assertEquals("JS_MODULE",r.diagnostics().get(0).code());
        }
    }
    @Test void importWritesAreRejectedIncludingDestructuringAndPrefixUpdates(){
        for(String write:new String[]{"x=2;","++x;","x++;","({x}={x:2});","[x]=[2];","for(x of [1]){}"}){
            TranspileResult r=new TypeScriptTranspiler(TranspileOptions.builder().module(ModuleKind.COMMONJS).build()).transpile("x.ts","import {x} from 'a';"+write);
            assertFalse(r.successful(),write);assertEquals("",r.javaScript());
        }
    }

}
