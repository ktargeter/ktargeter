package org.ktargeter

import kotlin.annotation.AnnotationTarget.*
import kotlin.test.*

@Target(VALUE_PARAMETER, FIELD, PROPERTY, PROPERTY_GETTER, PROPERTY_SETTER)
annotation class OnGetter

@Target(VALUE_PARAMETER, FIELD, PROPERTY, PROPERTY_GETTER, PROPERTY_SETTER)
annotation class OnSetter

@Target(VALUE_PARAMETER, FIELD, PROPERTY, PROPERTY_GETTER, PROPERTY_SETTER)
annotation class OnField

// Without PROPERTY the default applies to both the parameter and the field.
@Repeatable
@Target(VALUE_PARAMETER, FIELD, PROPERTY_GETTER)
annotation class OnBoth(val value: String)

@Target(VALUE_PARAMETER, FIELD)
annotation class Unmapped

class Example(@OnGetter @OnSetter @OnField @OnBoth("test") @Unmapped var value: String) {
    @OnGetter @OnSetter @OnField
    var other = ""

    @field:OnGetter
    var explicit = ""
}

class Plain(@OnBoth("plain") value: String) {
    val value = value
}

class Repeated(
    @OnBoth("one") @OnBoth("two") @field:OnBoth("keep") val value: String,
    @get:OnField @set:OnGetter var explicit: String
)

data class User(@OnBoth("user") val name: String)

class Body {
    @Email var address = ""
    @field:Email var explicit = ""
    @OnSetter val immutable = ""
    @OnGetter private val secret = ""
    @JvmField @OnGetter val direct = ""
    @OnSetter var limited = ""
        private set
}

class Explicit(
    @param:OnGetter val argument: String,
    @property:OnGetter val prop: String,
    @all:OnBoth("all") val every: String
)

class TargetingTest {
    private val type = Example::class.java
    private val repeated = Repeated::class.java
    private val body = Body::class.java

    @Test
    fun mapsDefaultTargetsOnlyOnce() {
        val parameter = type.declaredConstructors.single().parameters.single()
        for (name in listOf("value", "other")) {
            val field = type.getDeclaredField(name)
            val suffix = name.replaceFirstChar { it.uppercase() }
            val getter = type.getDeclaredMethod("get$suffix")
            val setter = type.getDeclaredMethod("set$suffix", String::class.java)
            val sites = listOf(parameter, field, getter, setter, setter.parameters.single())
            val targets = listOf(
                OnGetter::class.java to getter,
                OnSetter::class.java to setter,
                OnField::class.java to field
            )
            for ((annotation, target) in targets) {
                val actual = sites.flatMap { site -> site.getAnnotationsByType(annotation).map { site } }
                assertEquals(listOf(target), actual, "$annotation for $name")
            }
            if (name == "value") {
                assertTrue(getter.getAnnotationsByType(OnBoth::class.java).single().value == "test")
                assertTrue(sites.filter { it.isAnnotationPresent(OnBoth::class.java) } == listOf(getter))
                assertTrue(parameter.isAnnotationPresent(Unmapped::class.java))
                assertTrue(field.isAnnotationPresent(Unmapped::class.java))
            }
        }
        assertFalse(type.declaredMethods.any { it.name.endsWith("\$annotations") })
    }

    @Test
    fun preservesExplicitField() {
        assertTrue(type.getDeclaredField("explicit").isAnnotationPresent(OnGetter::class.java))
        assertFalse(type.getDeclaredMethod("getExplicit").isAnnotationPresent(OnGetter::class.java))
    }

    @Test
    fun ignoresPlainParameterWithSameName() {
        val plain = Plain::class.java.declaredConstructors.single().parameters.single()
        assertTrue(plain.getAnnotation(OnBoth::class.java).value == "plain")
    }

    @Test
    fun preservesRepeatableArguments() {
        val arguments = repeated.declaredConstructors.single().parameters
        assertTrue(arguments[0].getAnnotationsByType(OnBoth::class.java).isEmpty())
        val field = repeated.getDeclaredField("value")
        assertTrue(field.getAnnotationsByType(OnBoth::class.java).single().value == "keep")
        val getter = repeated.getDeclaredMethod("getValue")
        assertTrue(getter.getAnnotationsByType(OnBoth::class.java).map { it.value } == listOf("one", "two"))
    }

    @Test
    fun preservesExplicitAccessors() {
        val explicitGetter = repeated.getDeclaredMethod("getExplicit")
        val explicitSetter = repeated.getDeclaredMethod("setExplicit", String::class.java)
        assertTrue(explicitGetter.isAnnotationPresent(OnField::class.java))
        assertTrue(explicitSetter.isAnnotationPresent(OnGetter::class.java))
        assertFalse(explicitGetter.isAnnotationPresent(OnGetter::class.java))
        assertFalse(repeated.getDeclaredField("explicit").isAnnotationPresent(OnField::class.java))
    }

    @Test
    fun mapsJavaFieldDefaultOnly() {
        assertTrue(body.getDeclaredMethod("getAddress").isAnnotationPresent(Email::class.java))
        assertFalse(body.getDeclaredField("address").isAnnotationPresent(Email::class.java))
        assertTrue(body.getDeclaredField("explicit").isAnnotationPresent(Email::class.java))
        assertFalse(body.getDeclaredMethod("getExplicit").isAnnotationPresent(Email::class.java))
    }

    @Test
    fun removesGeneratedCopyParameterAnnotation() {
        val user = User::class.java
        assertEquals("user", user.getDeclaredMethod("getName").getAnnotation(OnBoth::class.java).value)
        val copy = user.getDeclaredMethod("copy", String::class.java)
        assertFalse(copy.parameters.single().isAnnotationPresent(OnBoth::class.java))
    }

    @Test
    fun preservesExplicitConstructorTargets() {
        val explicit = Explicit::class.java
        val args = explicit.declaredConstructors.single().parameters
        assertTrue(args[0].isAnnotationPresent(OnGetter::class.java))
        assertTrue(explicit.getDeclaredMethod("getProp\$annotations").isAnnotationPresent(OnGetter::class.java))
        assertTrue(args[2].isAnnotationPresent(OnBoth::class.java))
        assertTrue(explicit.getDeclaredField("every").isAnnotationPresent(OnBoth::class.java))
        assertTrue(explicit.getDeclaredMethod("getEvery").isAnnotationPresent(OnBoth::class.java))
    }

    @Test
    fun keepsDefaultsForMissingAccessors() {
        for (name in listOf("Immutable", "Limited", "Secret", "Direct")) {
            val annotation = if (name == "Immutable" || name == "Limited") OnSetter::class.java else OnGetter::class.java
            assertTrue(body.declaredMethods.any {
                it.name.endsWith("\$annotations") && it.name.contains(name, ignoreCase = true) &&
                    it.isAnnotationPresent(annotation)
            }, name)
        }
    }
}
