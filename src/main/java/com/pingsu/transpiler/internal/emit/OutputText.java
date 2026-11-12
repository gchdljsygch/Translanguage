package com.pingsu.transpiler.internal.emit;

import com.pingsu.transpiler.*;
import com.pingsu.transpiler.internal.parser.*;
import com.pingsu.transpiler.syntax.*;
import com.pingsu.transpiler.internal.js.*;
import com.pingsu.transpiler.internal.source.CompilationArtifact;
import java.util.*;

/** Lexical output policy with explicit provenance; ASI newlines and literal text survive. */
public final class OutputText {
    private OutputText() {}
    public static String apply(String name,String source,TranspileOptions options){return applyArtifact(name,CompilationArtifact.original(source,0),options).text();}
    public static CompilationArtifact applyArtifact(String name,CompilationArtifact input,TranspileOptions options) {
        boolean jsx=options.jsx().mode()==JsxMode.PRESERVE;String source=input.text();
        SourceParser.Language language=jsx?SourceParser.Language.JSX:SourceParser.Language.JAVASCRIPT;
        SourceParser.Result parsed=new RecursiveDescentParser().parse(name,source,language);
        if(!parsed.successful())throw new TargetFailure(parsed.diagnostics());
        Map<Integer,Integer> opaque=new HashMap<>();
        parsed.program().walk(n->{if(n.kind().equals("jsxText")||n.kind().equals("jsxString")){opaque.put(n.range().start(),n.range().end());return false;}return true;});
        CompilationArtifact.Builder out=new CompilationArtifact.Builder();int skip=-1;boolean pendingSpace=false,lineStart=true;Token previous=null;
        for(Token token:parsed.program().tokens()) {
            int start=token.range().start(),end=token.range().end();
            if(start<skip||token.kind()==TokenKind.EOF)continue;
            Integer opaqueEnd=opaque.get(start);
            if(opaqueEnd!=null){out.slice(input,start,opaqueEnd);skip=opaqueEnd;previous=token;pendingSpace=false;lineStart=false;continue;}
            if(token.kind()==TokenKind.COMMENT&&options.comments()!=CommentMode.ALL&&!(options.comments()==CommentMode.LEGAL&&legal(token.text()))) {
                boolean line=false;
                for(int i=start;i<end;i++){char c=source.charAt(i);if(c=='\n'||c=='\r'||c=='\u2028'||c=='\u2029'){out.slice(input,i,i+1);line=true;}}
                if(line){lineStart=true;pendingSpace=false;}else if(options.format()==OutputFormat.COMPACT)pendingSpace=true;else out.generated(" ");
                continue;
            }
            if(options.format()==OutputFormat.COMPACT&&token.kind()==TokenKind.WHITESPACE){pendingSpace=true;continue;}
            if(token.kind()==TokenKind.LINE_TERMINATOR){out.slice(input,start,end);lineStart=true;pendingSpace=false;continue;}
            if(pendingSpace&&!lineStart&&separate(previous,token))out.generated(" ");
            pendingSpace=false;out.slice(input,start,end);previous=token;lineStart=false;
        }
        CompilationArtifact result=out.build();
        if(!input.complete())result=result.incomplete();
        SourceParser.Result checked=new RecursiveDescentParser().parse(name,result.text(),language);
        if(!checked.successful())throw new TargetFailure(checked.diagnostics());
        if(options.format()==OutputFormat.READABLE) {
            JsProgram program=new JsProgram(name,result.text(),JsNode.from(checked.program()),checked.program().tokens());
            result=new ReadableJavaScriptPrinter(program).printArtifact(result);
        }
        return result;
    }
    private static boolean legal(String text){return text.startsWith("/*!")||text.contains("@license")||text.contains("@preserve");}
    private static boolean word(char c){return c>=128||c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_'||c=='$'||c=='\\';}
    private static boolean separate(Token a,Token b){
        if(a==null)return false;
        if(a.kind()==TokenKind.COMMENT||a.kind()==TokenKind.HASHBANG||b.kind()==TokenKind.COMMENT)return true;
        String left=a.text(),right=b.text();if(left.isEmpty()||right.isEmpty())return false;
        char x=left.charAt(left.length()-1),y=right.charAt(0);
        if(word(x)&&word(y))return true;
        if(a.kind()==TokenKind.NUMBER&&(y=='.'||word(y))||a.kind()==TokenKind.REGULAR_EXPRESSION&&word(y))return true;
        if(x=='.'&&Character.isDigit(y))return true;
        String pair=""+x+y;
        return Arrays.asList("++","--","**","&&","||","??","?.","+=","-=","*=","/=","%=","==","!=","<=",">=","<<",">>","=>","&=","|=","^=","//","/*","..","<!--","-->").contains(pair)
            ||x=='<'&&y=='!'||x=='-'&&y=='>';
    }
}
