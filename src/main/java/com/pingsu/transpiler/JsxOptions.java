package com.pingsu.transpiler;

import java.util.Objects;

/** Immutable JSX policy; factory names use qualified identifier syntax. */
public final class JsxOptions {
    private final JsxMode mode;
    private final String factory, fragment;
    private JsxOptions(JsxMode mode, String factory, String fragment) {
        this.mode = mode; this.factory = factory; this.fragment = fragment;
        if (mode == JsxMode.CLASSIC) new JsxLoweringPass(factory, fragment);
    }
    public static JsxOptions classic() { return classic("React.createElement", "React.Fragment"); }
    public static JsxOptions classic(String factory, String fragment) { return new JsxOptions(JsxMode.CLASSIC, factory, fragment); }
    public static JsxOptions preserve() { return new JsxOptions(JsxMode.PRESERVE, null, null); }
    public static JsxOptions reject() { return new JsxOptions(JsxMode.REJECT, null, null); }
    public JsxMode mode() { return mode; }
    public String factory() { return factory; }
    public String fragment() { return fragment; }
    @Override public boolean equals(Object other) {
        if (!(other instanceof JsxOptions)) return false;
        JsxOptions o = (JsxOptions) other;
        return mode == o.mode && Objects.equals(factory, o.factory) && Objects.equals(fragment, o.fragment);
    }
    @Override public int hashCode() { return Objects.hash(mode, factory, fragment); }
}
