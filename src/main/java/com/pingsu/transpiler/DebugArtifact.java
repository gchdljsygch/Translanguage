package com.pingsu.transpiler;

import java.util.Objects;

/** A syntactically valid intermediate artifact, never a successful executable result. */
public final class DebugArtifact {
    private final String text, stage;
    private final MediaType mediaType;
    public DebugArtifact(String text, String stage, MediaType mediaType) {
        this.text=Objects.requireNonNull(text); this.stage=Objects.requireNonNull(stage); this.mediaType=Objects.requireNonNull(mediaType);
    }
    public String text() { return text; }
    public String stage() { return stage; }
    public MediaType mediaType() { return mediaType; }
}
