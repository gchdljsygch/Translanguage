package com.pingsu.transpiler;

/** LOOSE omits TDZ and const write checks, retaining binding scopes and loop captures. */
public enum LexicalMode { STRICT, LOOSE }
