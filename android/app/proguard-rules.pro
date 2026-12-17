# Keep rules are added alongside qualified native protocol/provider dependencies.
# Kuromoji resolves dictionary binaries relative to its tokenizer's Java package.
-keepnames class com.atilika.kuromoji.ipadic.**
-keeppackagenames com.atilika.kuromoji.ipadic
# libsignal JNI resolves internal store callbacks using this exact return type.
# Renaming it changes the callback descriptor and breaks release session setup.
-keepnames class org.signal.libsignal.internal.NativeHandleGuard$Owner
# ONNX Runtime Android JNI looks up classes and native entrypoints reflectively.
-keep class ai.onnxruntime.** { *; }
# Native Bergamot JNI looks up BergamotNative entrypoints by exact name and signature.
-keep class co.fallsoft.vipi.immersion.BergamotNative {
    native <methods>;
}
# WebRTC JNI looks up org.webrtc callbacks and native peers reflectively.
-keep class org.webrtc.** { *; }
