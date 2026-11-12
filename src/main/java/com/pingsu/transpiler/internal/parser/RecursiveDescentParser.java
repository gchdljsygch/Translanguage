package com.pingsu.transpiler.internal.parser;

/** Handwritten recursive-descent grammar with a fresh, isolated session for every parse. */
public final class RecursiveDescentParser implements SourceParser {
    @Override public Result parse(String name, String source, Language language) {
        return parse(name,source,language,1);
    }
    public Result parse(String name,String source,Language language,int maxDiagnostics) {
        if(maxDiagnostics<1||maxDiagnostics>1000)throw new IllegalArgumentException("Invalid diagnostic budget");
        RecursiveDescentSession session = new RecursiveDescentSession(name, source, language, false);
        session.maxDiagnostics=maxDiagnostics;
        Result result = session.parse();
        // A module is strict from its first token, even when its first export occurs at the end.
        if (result.successful() && session.module()) {
            session = new RecursiveDescentSession(name, source, language, true);
            session.maxDiagnostics=maxDiagnostics;result=session.parse();
        }
        return result;
    }
}
