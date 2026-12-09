package io.github.aryapreetam.luta.gradle

/**
 * Production WebAssembly optimization policy configured by [LutaExtension.optimization].
 */
enum class Optimization {
    /**
     * Default production policy. Strips Binaryen flags that relax IEEE 754 floating-point
     * semantics (`--fast-math`, `-ffm`) or elide runtime traps (`--traps-never-happen`, `-tnh`),
     * while retaining WasmGC dead-code elimination and conservative binary compaction.
     */
    Safe,

    /**
     * Opt-in size-first policy. Retains upstream Kotlin/Wasm Binaryen passes and appends
     * `--strip-producers` and `--converge` for maximum payload compaction.
     */
    Aggressive
}
