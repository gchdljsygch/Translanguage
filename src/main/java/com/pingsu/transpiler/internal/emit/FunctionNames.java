package com.pingsu.transpiler.internal.emit;

import com.pingsu.transpiler.FunctionNameMode;

/** All compiler-generated naming operations share this descriptor policy. */
public final class FunctionNames {
    private FunctionNames() {}
    public static String statement(String value, String name, FunctionNameMode mode) { return statement(value,name,mode,false); }
    public static String inferredStatement(String value,String name,FunctionNameMode mode) { return statement(value,name,mode,true); }
    private static String statement(String value, String name, FunctionNameMode mode,boolean stringOnly) {
        if (mode == FunctionNameMode.STRICT)
            return "Object.defineProperty("+value+",'name',{value:"+name+",configurable:true});";
        return "(function(value,name){var d=Object.getOwnPropertyDescriptor(value,'name');"
            +(stringOnly?"if(d&&typeof d.value!=='string')return;":"")
            +"if(!d){if(Object.isExtensible(value))Object.defineProperty(value,'name',{value:name,writable:false,enumerable:false,configurable:true});}"
            +"else if(d.configurable)Object.defineProperty(value,'name',{value:name,writable:false,enumerable:false,configurable:true});"
            +"else if(Object.prototype.hasOwnProperty.call(d,'value')&&d.writable)Object.defineProperty(value,'name',{value:name});"
            +"})("+value+","+name+");";
    }
}
