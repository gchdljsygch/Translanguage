package com.pingsu.transpiler;

/** Module output policy. SCRIPT rejects module identity even for type-only modules. */
public enum ModuleKind { PRESERVE, COMMONJS, SCRIPT }
