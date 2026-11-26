# JNI_OnLoad registers these natives by name and constructs OcrException from native code.
-keepclasseswithmembernames,includedescriptorclasses class me.fleey.ppocr.ocr.internal.NativeEngine {
    native <methods>;
}
-keep class me.fleey.ppocr.ocr.OcrException {
    <init>(int, java.lang.String);
}
