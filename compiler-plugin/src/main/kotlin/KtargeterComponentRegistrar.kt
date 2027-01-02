package org.ktargeter

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration

@OptIn(ExperimentalCompilerApi::class)
class KtargeterComponentRegistrar : CompilerPluginRegistrar() {
    override val supportsK2 = true
    override val pluginId = "ktargeter"

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        val annotations = configuration[KEY_ANNOTATIONS] ?: return
        val mapping = annotations.associate { it.substringAfter(':') to it.substringBefore(':') }
        IrGenerationExtension.registerExtension(KtargeterExtension(mapping))
    }
}
