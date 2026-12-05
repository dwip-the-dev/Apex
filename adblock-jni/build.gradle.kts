plugins {
    id("org.jetbrains.kotlin.android") apply false
    id("com.android.library") apply false
}

// This is a placeholder for the Rust JNI module
// The actual build is done via cargo-ndk and the output .so files are placed in app/src/main/jniLibs/

tasks.register("buildRustJni") {
    group = "build"
    description = "Build Rust JNI library using cargo-ndk"
    doLast {
        println("Building Rust JNI library...")
        println("Run: cd adblock-jni && cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release")
    }
}

tasks.register("cleanRustJni") {
    group = "build"
    description = "Clean Rust JNI build artifacts"
    doLast {
        println("Cleaning Rust JNI library...")
        println("Run: cd adblock-jni && cargo clean")
    }
}