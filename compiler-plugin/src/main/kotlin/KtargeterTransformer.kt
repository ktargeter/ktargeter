package org.ktargeter

import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

@OptIn(UnsafeDuringIrConstructionAPI::class)
class KtargeterTransformer(
    private val annotationMapping: Map<String, String>
) : IrElementTransformerVoid() {
    override fun visitProperty(declaration: IrProperty): IrStatement {
        val field = declaration.backingField
        val initializer = (field?.initializer?.expression as? IrGetValue)
            ?.takeIf { it.origin == IrStatementOrigin.INITIALIZE_PROPERTY_FROM_PARAMETER }
        val parameter = initializer?.symbol?.owner as? IrValueParameter
        // FIR retains explicit use sites even when the JVM IR has already
        // distributed one source annotation over several declarations.
        val property = (declaration.metadata as? FirMetadataSource.Property)?.fir
        val constructor = (parameter?.parent as? IrConstructor)?.metadata as? FirMetadataSource.Function
        val argument = (constructor?.fir as? FirConstructor)?.valueParameters?.find { it.name == parameter.name }
        val explicit = sequenceOf(property?.annotations, property?.backingField?.annotations, argument?.annotations)
            .filterNotNull()
            .flatten()
            .filter { it.useSiteTarget != null }
            .mapNotNull { it.source?.startOffset }
            .toSet()

        for (source in listOfNotNull(parameter, declaration, field)) {
            source.annotations = source.annotations.filter { annotation ->
                if (annotation.startOffset in explicit) return@filter true
                val destination = when (annotationMapping[annotation.type.classFqName?.asString()]) {
                    "field" -> field
                    "get" -> declaration.getter?.takeIf { it.isEmitted(field) }
                    "set" -> declaration.setter?.takeIf { it.isEmitted(field) }
                    else -> null
                } ?: return@filter true
                if (parameter != null) removeCopyAnnotation(declaration, annotation)
                if (source === destination) return@filter true
                if (destination.annotations.none { it.sameOccurrence(annotation) }) {
                    destination.annotations += annotation
                }
                false
            }
        }
        return super.visitProperty(declaration)
    }

    private fun IrSimpleFunction.isEmitted(field: IrField?) =
        field?.annotations.orEmpty().none { it.type.classFqName?.asString() == "kotlin.jvm.JvmField" } &&
            !(visibility == DescriptorVisibilities.PRIVATE && origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR)

    private fun removeCopyAnnotation(property: IrProperty, annotation: IrAnnotation) {
        val owner = property.parent as? IrClass ?: return
        if (!owner.isData) return
        val copy = owner.declarations.filterIsInstance<IrSimpleFunction>().find {
            it.origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER && it.name.asString() == "copy"
        } ?: return
        val parameter = copy.parameters.find { it.name == property.name } ?: return
        parameter.annotations = parameter.annotations.filterNot { it.sameOccurrence(annotation) }
    }

    private fun IrAnnotation.sameOccurrence(other: IrAnnotation) =
        startOffset == other.startOffset && endOffset == other.endOffset && type.classFqName == other.type.classFqName
}
