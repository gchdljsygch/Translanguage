package com.pingsu.transpiler.internal.emit;

import com.pingsu.transpiler.internal.source.CompilationArtifact;

/** Source Map v3 encoder. All generated and original columns are UTF-16, not code points. */
public final class SourceMapWriter {
    private static final String BASE64="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private SourceMapWriter(){}
    public static String write(String sourceName,String original,String file,CompilationArtifact artifact){
        int[] lines=new int[original.length()+1],columns=new int[original.length()+1];int line=0,column=0;
        for(int i=0;i<original.length();i++){
            lines[i]=line;columns[i]=column;char c=original.charAt(i);
            if(c=='\r'){if(i+1<original.length()&&original.charAt(i+1)=='\n'){i++;lines[i]=line;columns[i]=column+1;}line++;column=0;}
            else if(c=='\n'||c=='\u2028'||c=='\u2029'){line++;column=0;}else column++;
        }
        lines[original.length()]=line;columns[original.length()]=column;
        StringBuilder mappings=new StringBuilder();int generatedColumn=0,previousGenerated=0,previousLine=0,previousColumn=0,lastOrigin=-2;boolean segment=false;
        for(int i=0;i<artifact.text().length();i++){
            char c=artifact.text().charAt(i);int origin=artifact.origin(i);
            if(c=='\r'||c=='\n'||c=='\u2028'||c=='\u2029'){
                if(c=='\r'&&i+1<artifact.text().length()&&artifact.text().charAt(i+1)=='\n')i++;
                mappings.append(';');generatedColumn=previousGenerated=0;segment=false;lastOrigin=-2;continue;
            }
            // Every original code unit is explicit; repeated anchors and generated runs use one segment.
            if(origin>=0||lastOrigin!=-1){
                if(origin!=lastOrigin||!segment){
                    if(segment)mappings.append(',');segment=true;
                    vlq(mappings,generatedColumn-previousGenerated);previousGenerated=generatedColumn;
                    if(origin>=0){vlq(mappings,0);vlq(mappings,lines[origin]-previousLine);vlq(mappings,columns[origin]-previousColumn);previousLine=lines[origin];previousColumn=columns[origin];}
                }
            }
            lastOrigin=origin;generatedColumn++;
        }
        return "{\"version\":3,"+(file==null?"":"\"file\":"+json(file)+",")+"\"sources\":["+json(sourceName)+"],\"sourcesContent\":["+json(original)+"],\"names\":[],\"mappings\":"+json(mappings.toString())+"}";
    }
    private static void vlq(StringBuilder out,int value){long n=value<0?((-((long)value))<<1)|1:((long)value)<<1;do{int d=(int)(n&31);n>>>=5;if(n!=0)d|=32;out.append(BASE64.charAt(d));}while(n!=0);}
    public static String json(String value){StringBuilder out=new StringBuilder("\"");for(int i=0;i<value.length();i++){char c=value.charAt(i);switch(c){case '"':out.append("\\\"");break;case '\\':out.append("\\\\");break;case '\n':out.append("\\n");break;case '\r':out.append("\\r");break;case '\t':out.append("\\t");break;default:if(c<32||c=='\u2028'||c=='\u2029')out.append(String.format("\\u%04x",(int)c));else out.append(c);}}return out.append('"').toString();}
}
