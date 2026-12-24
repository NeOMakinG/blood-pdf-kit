# Known issues and workarounds

- Blood #417: projects depending on jni/objc are refused. The platform layers are written in Kotlin and Swift and call the Blood C ABI, so no Blood project depends on jni/objc.
- Blood #689: no Android staticlib. We ship a cdylib (`libpdfk.so`) for Android.
- Android text, search, forms and passwords need Android 15 (API 35). Older versions return `E_UNSUPPORTED`.
- `pkg/pdf` cannot read encrypted files and only decodes simple fonts for text.
- `PdfEngine.experimentalPreV` is untested on hardware.
