package com.pingsu.transpiler;

import com.pingsu.transpiler.internal.source.*;
import com.pingsu.transpiler.syntax.SourceRange;
import java.util.*;

/** Non-overlapping edits with composable, explicit original coordinates. */
final class SourceEdits {
    private static final class Edit {
        final SourceRange range;final String replacement;final int origin;
        Edit(SourceRange range,String replacement,int origin){this.range=range;this.replacement=replacement;this.origin=origin;}
    }
    private final SourceText source;
    private final List<Edit> edits=new ArrayList<>();
    SourceEdits(String source){this.source=new SourceText(source);}
    void replace(SourceRange range,String replacement){replace(range,replacement,range.length()==0?-1:range.start());}
    void replace(SourceRange range,String replacement,int origin){
        source.checkRange(range);Objects.requireNonNull(replacement);
        for(Edit edit:edits){SourceRange existing=edit.range;
            boolean interior=range.length()==0&&existing.start()<range.start()&&range.start()<existing.end()
                ||existing.length()==0&&range.start()<existing.start()&&existing.start()<range.end();
            if(range.overlaps(existing)||interior)throw new IllegalStateException("Overlapping transformation edits: "+existing+" and "+range);
        }
        edits.add(new Edit(range,replacement,origin));
    }
    void append(String text){replace(SourceRange.at(source.length()),text);}
    String render(){return render(new SourceRange(0,source.length()));}
    String render(SourceRange range){
        StringBuilder out=new StringBuilder();int cursor=range.start();
        for(Edit edit:ordered(range)){out.append(source.text(),cursor,edit.range.start()).append(edit.replacement);cursor=edit.range.end();}
        return out.append(source.text(),cursor,range.end()).toString();
    }
    private List<Edit> ordered(SourceRange range){
        source.checkRange(range);List<Edit> ordered=new ArrayList<>();for(Edit edit:edits)if(range.contains(edit.range))ordered.add(edit);
        ordered.sort(Comparator.comparingInt((Edit e)->e.range.start()).thenComparingInt(e->e.range.end()));return ordered;
    }
    CompilationArtifact artifact(CompilationArtifact input){return artifact(input,new SourceRange(0,source.length()));}
    private CompilationArtifact artifact(CompilationArtifact input,SourceRange range){
        List<Edit> ordered=ordered(range);
        CompilationArtifact.Builder out=new CompilationArtifact.Builder();int cursor=range.start();
        for(Edit edit:ordered){out.slice(input,cursor,edit.range.start()).replacement(edit.replacement,input.origin(edit.origin));cursor=edit.range.end();}
        return out.slice(input,cursor,range.end()).build();
    }
}
