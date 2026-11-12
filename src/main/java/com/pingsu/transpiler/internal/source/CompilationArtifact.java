package com.pingsu.transpiler.internal.source;

import com.pingsu.transpiler.*;
import java.util.*;

/** Immutable text with explicit original UTF-16 origins. -1 denotes generated text. */
public final class CompilationArtifact {
    private final String text;
    private final int[] origins;
    private final boolean complete;
    private final int endOrigin;
    public CompilationArtifact(String text,int[] origins,boolean complete){this(text,origins,complete,-1);}
    private CompilationArtifact(String text,int[] origins,boolean complete,int endOrigin){
        if(text.length()!=origins.length)throw new IllegalArgumentException("Origin count differs from text length");
        this.text=text;this.origins=origins.clone();this.complete=complete;this.endOrigin=endOrigin;
    }
    public static CompilationArtifact original(String text,int offset){int[] origins=new int[text.length()];for(int i=0;i<origins.length;i++)origins[i]=i+offset;return new CompilationArtifact(text,origins,true,offset+text.length());}
    public static CompilationArtifact unmapped(String text){int[] origins=new int[text.length()];Arrays.fill(origins,-1);return new CompilationArtifact(text,origins,false);}
    public String text(){return text;}
    public int origin(int offset){return offset==origins.length?endOrigin:offset>=0&&offset<origins.length?origins[offset]:-1;}
    public boolean complete(){return complete;}
    public CompilationArtifact incomplete(){return new CompilationArtifact(text,origins,false,endOrigin);}
    public Diagnostic diagnostic(Diagnostic diagnostic,String original){
        int offset=offset(text,diagnostic.line(),diagnostic.column()),origin=origin(offset);
        if(origin<0)return new Diagnostic(diagnostic.sourceName(),1,1,diagnostic.code(),"[generated stage "+diagnostic.line()+":"+diagnostic.column()+"; original location unavailable] "+diagnostic.message());
        if(original.startsWith("\uFEFF")){original=original.substring(1);origin=Math.max(0,origin-1);}
        SourceText.Location location=new SourceText(original).location(origin);
        return new Diagnostic(diagnostic.sourceName(),location.line(),location.column(),diagnostic.code(),diagnostic.message());
    }
    public static int offset(String source,int line,int column){
        int at=0,current=1;
        while(at<source.length()&&current<line){char c=source.charAt(at++);if(c=='\r'){if(at<source.length()&&source.charAt(at)=='\n')at++;current++;}else if(c=='\n'||c=='\u2028'||c=='\u2029')current++;}
        for(int i=1;i<column&&at<source.length();i++)at+=Character.charCount(source.codePointAt(at));
        return at;
    }
    public static final class Builder {
        private final StringBuilder text=new StringBuilder();
        private int[] origins=new int[256];private int size;private int endOrigin=-1;private boolean complete=true;
        private void capacity(int n){if(size+n>origins.length)origins=Arrays.copyOf(origins,Math.max(size+n,origins.length*2));}
        public Builder slice(CompilationArtifact source,int start,int end){capacity(end-start);text.append(source.text,start,end);System.arraycopy(source.origins,start,origins,size,end-start);size+=end-start;endOrigin=source.origin(end);complete&=source.complete;return this;}
        public Builder generated(String value){return replacement(value,-1);}
        public Builder replacement(String value,int origin){capacity(value.length());text.append(value);Arrays.fill(origins,size,size+value.length(),origin);size+=value.length();endOrigin=origin;return this;}
        public CompilationArtifact build(){return new CompilationArtifact(text.toString(),Arrays.copyOf(origins,size),complete,endOrigin);}
    }
}
