-keep class app.iris.nativecore.** { *; }

# JNA resolves fields and callbacks by their original JVM names. Its desktop window
# helpers cannot run on Android and must be unreachable in the optimized binary.
-keep class !com.sun.jna.Native,!com.sun.jna.Native$AWT,com.sun.jna.** { *; }
-keepnames class com.sun.jna.Native { *; }
-keep class com.sun.jna.Native {
    <fields>;
    *** fromNative(...);
    *** toNative(...);
    *** nativeType(...);
    *** getConversion(...);
    *** getNativeSize(...);
    *** getStructureAlignment(...);
    *** getTypeMapper(...);
    *** getStringEncoding(...);
    *** getCallbackExceptionHandler(...);
    *** getPointer(...);
    *** getString(...);
    *** getBytes(...);
    *** getTerminationFlag(...);
    *** dispose(...);
}
-checkdiscard class com.sun.jna.Native$AWT
