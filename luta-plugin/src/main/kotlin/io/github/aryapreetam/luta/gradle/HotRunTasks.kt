package io.github.aryapreetam.luta.gradle

import org.gradle.process.ExecOperations
import javax.inject.Inject

abstract class HotRunJsTask @Inject constructor(
    execOperations: ExecOperations
) : HotRunTargetTask(execOperations)

abstract class HotRunWasmTask @Inject constructor(
    execOperations: ExecOperations
) : HotRunTargetTask(execOperations)
