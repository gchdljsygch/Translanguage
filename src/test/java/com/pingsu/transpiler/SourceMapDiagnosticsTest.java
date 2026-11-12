package com.pingsu.transpiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class SourceMapDiagnosticsTest {
    @TempDir Path temporary;
    TranspileReport report(TranspileOptions options,String source){return new TypeScriptTranspiler(options).transpileDetailed("source.ts",source);}
    @Test void collectsIndependentParserErrorsWithABudget(){
        String source="const a=;\nconst b=;\nconst c=;";
        for(int budget:new int[]{1,2,3,10}){
            TranspileReport r=report(TranspileOptions.builder().diagnostics(DiagnosticMode.COLLECT).maxDiagnostics(budget).build(),source);
            assertFalse(r.result().successful());assertEquals(Math.min(3,budget),r.result().diagnostics().size(),r.result().diagnostics().toString());assertEquals("",r.result().javaScript());
        }
        assertEquals(1,report(TranspileOptions.builder().build(),source).result().diagnostics().size());
    }
    @Test void targetErrorsAndSyntheticExportPointAtOriginalSource(){
        TranspileReport r=report(TranspileOptions.builder().target(JavaScriptTarget.ES6).diagnostics(DiagnosticMode.COLLECT).build(),"\nconst a=1n;\nconst b=import.meta;");
        assertEquals(2,r.result().diagnostics().size());assertEquals(2,r.result().diagnostics().get(0).line());assertEquals(3,r.result().diagnostics().get(1).line());
        r=report(TranspileOptions.builder().target(JavaScriptTarget.ES5).build(),"\n\nexport type A=number;");
        assertFalse(r.result().successful());assertEquals(3,r.result().diagnostics().get(0).line());assertEquals(1,r.result().diagnostics().get(0).column());assertEquals("source.ts",r.result().diagnostics().get(0).sourceName());
    }
    @Test void inlineAndExternalMetadataSurviveCommentRemoval()throws Exception{
        TranspileOptions base=TranspileOptions.builder().sourceMap(SourceMapMode.EXTERNAL).sourceMapFile("result.js").sourceMappingUrl("result.js.map").comments(CommentMode.NONE).build();
        TranspileReport external=report(base,"/* remove */const x:number=1;");
        assertTrue(external.result().successful());assertTrue(external.sourceMapComplete());assertTrue(external.result().javaScript().contains("//# sourceMappingURL=result.js.map"));assertFalse(external.result().javaScript().contains("remove"));
        TranspileReport inline=report(base.toBuilder().sourceMap(SourceMapMode.INLINE).build(),"const x:number=1;");
        String encoded=inline.result().javaScript().split("base64,")[1].trim();assertEquals(inline.sourceMap().get(),new String(Base64.getDecoder().decode(encoded),java.nio.charset.StandardCharsets.UTF_8));
        Files.writeString(temporary.resolve("map.json"),external.sourceMap().get());assertEquals("3 result.js source.ts",new JavaScriptRuntime(temporary).run("const m=require('./map.json');console.log(m.version,m.file,m.sources[0]);","script"));
    }
    @Test void actualMappingsTrackUtf16BomCrlfAndFormatting()throws Exception{
        String source="\uFEFFconst emoji:string='😀';\r\nconst value:number=emoji;\r\nconsole.log(value);";
        for(OutputFormat format:OutputFormat.values()) {
            TranspileReport r=report(TranspileOptions.builder().sourceMap(SourceMapMode.EXTERNAL).format(format).build(),source);
            assertTrue(r.result().successful(),r.result().diagnostics().toString());assertTrue(r.sourceMapComplete());
            Files.writeString(temporary.resolve("map.json"),r.sourceMap().get());Files.writeString(temporary.resolve("output.js"),r.result().javaScript());
            // Decode v3 deltas independently in Node, locating a source token after erased types.
            String script="const fs=require('fs'),m=require('./map.json'),out=fs.readFileSync(__dirname+'/output.js','utf8'),alphabet='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';let sl=0,sc=0,si=0,found=[];m.mappings.split(';').forEach((line,gl)=>{let gc=0;line.split(',').filter(Boolean).forEach(seg=>{let nums=[],n=0,shift=0;for(const c of seg){let v=alphabet.indexOf(c);n|=(v&31)<<shift;if(v&32)shift+=5;else{nums.push((n&1)?-(n>>>1):n>>>1);n=shift=0;}}gc+=nums[0];if(nums.length===4){si+=nums[1];sl+=nums[2];sc+=nums[3];if(out.split(/\\r?\\n/)[gl].slice(gc).startsWith('console'))found.push([sl,sc]);}});});console.log(JSON.stringify(found));";
            assertEquals("[[2,0]]",new JavaScriptRuntime(temporary).run(script,"script"));
        }
    }
    @Test void missingLoweringProvenanceIsExplicitAndDebugOutputIsSeparate(){
        TranspileReport r=report(TranspileOptions.builder().target(JavaScriptTarget.ES5).sourceMap(SourceMapMode.EXTERNAL).build(),"let x=1;function read(){return x;}");
        assertTrue(r.result().successful());assertFalse(r.sourceMapComplete());assertTrue(r.notices().stream().anyMatch(n->n.startsWith("SOURCE_MAP_INCOMPLETE")));
        r=report(TranspileOptions.builder().target(JavaScriptTarget.ES5).debugArtifact(DebugArtifactMode.LAST_VALID_STAGE).build(),"export const x=1;");
        assertFalse(r.result().successful());assertEquals("",r.result().javaScript());assertTrue(r.debugArtifact().isPresent());assertEquals(MediaType.JS,r.debugArtifact().get().mediaType());
    }
    @Test void declaredRuntimeCapabilitiesAreCheckedWithoutGuessing(){
        TranspileOptions base=TranspileOptions.builder().target(JavaScriptTarget.ES5).runtimeCapabilities(Collections.emptySet()).build();
        assertTrue(report(base,"const x=1;").result().successful());
        TranspileReport r=report(base,"const x=1n;");assertFalse(r.result().successful());assertEquals("JS_RUNTIME",r.result().diagnostics().get(0).code());
        assertTrue(report(base.toBuilder().runtimeCapabilities(Collections.singleton("BigInt")).build(),"const x=1n;").result().successful());
        assertTrue(report(TranspileOptions.builder().target(JavaScriptTarget.ES2021).build(),"async function f(){}").runtimeRequirements().isEmpty());
    }
}
