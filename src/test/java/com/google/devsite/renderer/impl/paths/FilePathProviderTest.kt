/*
 * Copyright 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.devsite.renderer.impl.paths

import com.google.common.truth.Truth.assertThat
import com.google.devsite.capitalize
import com.google.devsite.renderer.Language
import com.google.devsite.renderer.impl.ClassGraph
import com.google.devsite.testing.ConverterTestBase
import com.google.devsite.util.ComposeProperties
import com.google.devsite.util.isForFunctionGroup
import kotlinx.coroutines.runBlocking
import org.jetbrains.dokka.links.Callable
import org.jetbrains.dokka.links.DRI
import org.jetbrains.dokka.links.TypeConstructor
import org.jetbrains.dokka.model.DModule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
internal class FilePathProviderTest(private val displayLanguage: Language) :
    ConverterTestBase(displayLanguage) {

    /** A path provider without a documentables graph. */
    private val pathProvider =
        pathProvider(
            externalLocationProvider = externalProvider,
            packageNames = setOf("androidx.example"),
        )

    /** Creates a path provider with a documentables graph based on the [dModule]. */
    private fun pathProviderForModule(
        dModule: DModule,
        externalLocationProvider: ExternalDokkaLocationProvider? = null,
    ) =
        pathProvider(
            externalLocationProvider = externalLocationProvider,
            classGraph = classGraph(dModule),
            packages = dModule.packages,
        )

    @Test
    fun `Root package has correct link`() {
        val dri = DRI()

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("[JVM root]")
        assertThat(url).isEmpty()
    }

    @Test
    fun `Package has correct link`() {
        val dri = DRI(packageName = "androidx.example")

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("androidx.example")
        assertPath(url, "androidx/example/package-summary.html")
    }

    @Test
    fun `Class has correct link`() {
        val dri = DRI(packageName = "androidx.example", classNames = "Foo")

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("Foo")
        assertPath(url, "androidx/example/Foo.html")
    }

    @Test
    fun `Top-level function has correct link`() {
        val dri =
            DRI(
                packageName = "androidx.example",
                callable = Callable(name = "foo", params = emptyList()),
            )

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("foo")
        assertPath(url, "androidx/example/package-summary.html#foo()")
    }

    @Test
    fun `Function with params has correct link`() {
        val dri =
            DRI(
                packageName = "androidx.example",
                callable =
                    Callable(
                        name = "foo",
                        params =
                            listOf(
                                TypeConstructor(
                                    fullyQualifiedName = "kotlin.String",
                                    params = emptyList(),
                                ),
                                TypeConstructor(
                                    fullyQualifiedName = "kotlin.Int",
                                    params = emptyList(),
                                ),
                            ),
                    ),
            )

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("foo")
        assertPath(url, "androidx/example/package-summary.html#foo(kotlin.String,kotlin.Int)")
    }

    @Test
    fun `Function with receiver and params has correct link`() {
        val dri =
            DRI(
                packageName = "androidx.example",
                callable =
                    Callable(
                        name = "foo",
                        receiver =
                            TypeConstructor(
                                fullyQualifiedName = "kotlin.String",
                                params = emptyList(),
                            ),
                        params =
                            listOf(
                                TypeConstructor(
                                    fullyQualifiedName = "kotlin.Int",
                                    params = emptyList(),
                                )
                            ),
                    ),
            )

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("foo")
        assertPath(url, "androidx/example/package-summary.html#(kotlin.String).foo(kotlin.Int)")
    }

    @Test
    fun `Type bound function has correct link`() {
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo",
                callable = Callable(name = "foo", params = emptyList()),
            )

        val (name, url) = pathProvider.forReference(dri)

        assertThat(name).isEqualTo("foo")
        assertPath(url, "androidx/example/Foo.html#foo()")
    }

    @Test
    fun `Enum class values have the correct link`() {
        val module =
            """
            class Outer {
                 enum class Inner {
                     FOO
                 }
            }
            """
                .trimIndent()
                .render()
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = "Outer.Inner.FOO",
                extra =
                    "{\"org.jetbrains.dokka.links.EnumEntryDRIExtra\":" +
                        "{\"key\":\"org.jetbrains.dokka.links.EnumEntryDRIExtra\"}}",
            )

        val (name, url) = pathProviderForModule(module).forReference(dri)

        assertThat(name).isEqualTo("Outer.Inner.FOO")
        assertPath(url, "androidx/example/Outer.Inner.html#FOO")
    }

    @Test
    fun `Attempts to resolve link externally`() {
        val enternalDri =
            DRI(
                packageName = "external.example",
                classNames = "Foo",
                callable = Callable(name = "foo", params = emptyList()),
            )

        val external =
            object : ExternalDokkaLocationProvider {
                override fun resolve(dri: DRI): String? {
                    return when (dri.packageName!!) {
                        "external.example" ->
                            "http://non.com/external/example/${dri.classNames}.format"
                        else -> null
                    }
                }
            }

        val (_, url) = pathProvider(external).forReference(enternalDri)
        assertThat(url).isEqualTo("http://non.com/external/example/Foo.format")
    }

    @Test
    fun `Attempts to resolve link externally and falls back when it can't`() {
        val internalDri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo",
                callable = Callable(name = "foo", params = emptyList()),
            )

        val external =
            object : ExternalDokkaLocationProvider {
                override fun resolve(dri: DRI): String? {
                    return when (dri.packageName!!) {
                        "external.example" ->
                            "http://non.com/external/example/${dri.classNames}.format"
                        else -> null
                    }
                }
            }

        val (_, url) =
            pathProvider(external, packageNames = setOf("androidx.example"))
                .forReference(internalDri)
        assertPath(url, "androidx/example/Foo.html#foo()")
    }

    @Test
    fun `Missing package list entry prints warning`() {
        val externalDri = DRI(packageName = "com.external", classNames = "Bar")
        val (name, url) = pathProvider.forReference(externalDri)

        assertThat(name).isEqualTo("com.external.Bar")
        assertThat(url).isEmpty()
        val expected =
            "WARN: Missing package-list for com.external (go/dackka#missing-package-list)"
        assertThat(logs).contains(expected)
    }

    @Test
    fun `Missing package list entry is correctly unlinked for top level function`() {
        val externalDri =
            DRI(
                packageName = "com.external",
                callable = Callable(name = "foo", params = emptyList()),
            )
        val (name, url) = pathProvider.forReference(externalDri)

        assertThat(name).isEqualTo("com.external.foo")
        assertThat(url).isEmpty()
        val expected =
            "WARN: Missing package-list for com.external (go/dackka#missing-package-list)"
        assertThat(logs).contains(expected)
    }

    @Test
    fun `findInDocumentablesGraph finds top level documentable by DRI`() {
        val module =
            """
            |class Foo {}
            """
                .trimIndent()
                .render()
        val dri = DRI(packageName = "androidx.example", classNames = "Foo", callable = null)
        val actual = pathProviderForModule(module).findInDocumentablesGraph(dri)?.name
        val expected = "Foo"
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `findInDocumentablesGraph finds nested documentable by DRI`() {
        val module =
            """
            |class Outer {
            |    class Inner {}
            |}
            """
                .trimIndent()
                .render()
        val dri = DRI(packageName = "androidx.example", classNames = "Outer.Inner", callable = null)
        val actual = pathProviderForModule(module).findInDocumentablesGraph(dri)?.name
        val expected = "Inner"
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `findInDocumentablesGraph finds deeply nested documentable by DRI`() {
        val module =
            """
            |class A { class B { class C { class D {} } } }
            """
                .trimIndent()
                .render()
        val dri = DRI(packageName = "androidx.example", classNames = "A.B.C.D", callable = null)
        val actual = pathProviderForModule(module).findInDocumentablesGraph(dri)?.name
        val expected = "D"
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `findInDocumentablesGraph finds top level functions by DRI`() {
        val module =
            """
            fun topLevelFun() = Unit
            """
                .trimIndent()
                .render()
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = null,
                callable = Callable(name = "topLevelFun", params = emptyList()),
            )
        val foundDocumentable = pathProviderForModule(module).findInDocumentablesGraph(dri)
        assertThat(foundDocumentable?.name).isEqualTo("topLevelFun")
    }

    @Test
    fun `findInDocumentablesGraph finds top level properties by DRI`() {
        val module =
            """
            val topLevelVal = 0
            """
                .trimIndent()
                .render()
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = null,
                callable = Callable(name = "topLevelVal", params = emptyList(), isProperty = true),
            )
        val foundDocumentable = pathProviderForModule(module).findInDocumentablesGraph(dri)
        assertThat(foundDocumentable?.name).isEqualTo("topLevelVal")
    }

    @Test
    fun `findInDocumentablesGraph finds packages by DRI`() {
        val module =
            """
            class Foo
            """
                .trimIndent()
                .render()
        val dri = DRI(packageName = "androidx.example", classNames = null)
        val foundDocumentable = pathProviderForModule(module).findInDocumentablesGraph(dri)
        assertThat(foundDocumentable?.name).isEqualTo("androidx.example")
    }

    @Test
    fun `Reference to hoisted companion value goes to the containing classlike page`() {
        // Check for all kinds of [DClasslike]s that implement [WithCompanion]
        val module =
            """
            |class FooClass {
            |    companion object {
            |        @JvmField val hoistedVal = 3
            |    }
            |}
            |annotation class FooAnnotation {
            |    companion object {
            |        @JvmField val hoistedVal = 3
            |    }
            |    }
            |}
            |interface FooInterface {
            |    companion object {
            |        @JvmField val hoistedVal = 3
            |    }
            |}
            |enum FooEnum {
            |    companion object {
            |        @JvmField val hoistedVal = 3
            |    }
            |}
            """
                .trimIndent()
                .render()
        for (name in listOf("FooClass", "FooAnnotation", "FooInterface", "FooEnum")) {
            val dri =
                DRI(
                    packageName = "androidx.example",
                    classNames = "$name.Companion",
                    callable =
                        Callable(name = "hoistedVal", params = emptyList(), isProperty = true),
                )
            val reference = pathProviderForModule(module).forReference(dri)
            assertThat(reference.name).isEqualTo("hoistedVal")
            assertThat(reference.url.urlSuffix()).isEqualTo("$name.html#hoistedVal")
        }
    }

    @Test
    fun `Reference to non-hoisted in Java companion function goes to the companion page in Java`() {
        val funName = "nonHoistedInJavaFun"
        val module =
            """
            |class Foo {
            |    companion object {
            |        fun $funName() = Unit
            |    }
            |}
        """
                .trimIndent()
                .render()
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo.Companion",
                callable = Callable(name = funName, params = emptyList()),
            )
        val reference = pathProviderForModule(module).forReference(dri)
        assertThat(reference.name).isEqualTo(funName)
        // All functions are hoisted in Kotlin
        val expected =
            when (displayLanguage) {
                Language.JAVA -> "Foo.Companion.html#$funName()"
                Language.KOTLIN -> "Foo.html#$funName()"
            }
        assertThat(reference.url.urlSuffix()).isEqualTo(expected)
    }

    @Test
    fun `Reference to hoisted function of named companion goes to the class page`() {
        val module =
            """
            |class Foo {
            |    companion object FooCompanion {
            |        @JvmStatic fun hoistedFun() = Unit
            |    }
            |}
            """
                .trimIndent()
                .render()
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo.FooCompanion",
                callable = Callable(name = "hoistedFun", params = emptyList()),
            )
        val reference = pathProviderForModule(module).forReference(dri)
        assertThat(reference.name).isEqualTo("hoistedFun")
        assertThat(reference.url.urlSuffix()).isEqualTo("Foo.html#hoistedFun()")
    }

    @Test
    fun `Reference to non-hoisted in Java companion property goes to the companion page in Java`() {
        val propertyName = "nonHoistedVal"
        val module =
            """
            |class Foo {
            |    companion object FooCompanion {
            |        val $propertyName = 0
            |    }
            |}
        """
                .trimIndent()
                .render()
        val dri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo.FooCompanion",
                callable = Callable(name = "nonHoistedVal", params = emptyList(), isProperty = true),
            )
        val reference = pathProviderForModule(module).forReference(dri)
        assertThat(reference.name).isEqualTo(propertyName)
        // All properties are hoisted in Kotlin
        val expected =
            when (displayLanguage) {
                Language.JAVA -> "Foo.FooCompanion.html#get${propertyName.capitalize()}()"
                Language.KOTLIN -> "Foo.html#$propertyName"
            }
        assertThat(reference.url.urlSuffix()).isEqualTo(expected)
    }

    @Test
    fun `No link is created for a suspend function type`() {
        val suspendFunctionDri =
            DRI(packageName = "kotlin.coroutines", classNames = "SuspendFunction2")

        val external =
            object : ExternalDokkaLocationProvider {
                override fun resolve(dri: DRI): String? {
                    return when (dri.packageName!!) {
                        "kotlin.coroutines" -> "http://non.empty"
                        else -> null
                    }
                }
            }

        val (name, url) = pathProvider(external).forReference(suspendFunctionDri)

        assertThat(name).isEqualTo("SuspendFunction2")
        assertThat(url).isEqualTo("")
    }

    @Test
    fun `Correct link is created for function group`() {
        val composableDri =
            DRI(
                packageName = "androidx.example",
                classNames = "TestComposable.composable",
                extra = ComposeProperties.FunctionGroupDriExtra.extraContainer,
            )
        assertThat(composableDri.isForFunctionGroup()).isTrue()

        val (name, url) =
            pathProvider(externalProvider, packageNames = setOf("androidx.example"))
                .forReference(composableDri)
        assertThat(name).isEqualTo("TestComposable")
        assertThat(url.urlSuffix()).isEqualTo("TestComposable.composable.html")
    }

    @Test
    fun `Correct link is created for function of a function group`() {
        kotlinOnly {
            val module =
                renderCompose(
                    """
                    @Composable fun TestComposable() = Unit
                    """
                        .trimIndent()
                )
            val dri =
                DRI(
                    packageName = "com.example",
                    classNames = null,
                    callable = Callable("TestComposable", params = emptyList()),
                )

            val (name, url) = pathProviderForModule(module).forReference(dri)
            assertThat(name).isEqualTo("TestComposable")
            assertThat(url.urlSuffix()).isEqualTo("TestComposable.composable.html#TestComposable()")
        }
    }

    @Test
    fun `Correct links for const property`() {
        val module =
            """
            object Foo {
                const val CONST_VAL = true
            }
            """
                .render()

        val constDri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo",
                callable = Callable(name = "CONST_VAL", params = emptyList(), isProperty = true),
            )
        val constReference = pathProviderForModule(module).forReference(constDri)
        assertThat(constReference.name).isEqualTo("CONST_VAL")
        // A const is treated as a property in both java and kotlin
        assertThat(constReference.url.urlSuffix()).isEqualTo("Foo.html#CONST_VAL")
    }

    @Test
    fun `Correct links for property using get JvmName`() {
        val module =
            """
            object Foo {
                @get:JvmName("specialGetterName")
                val hasSpecialGetterName = true
            }
            """
                .render()

        val specialGetterDri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo",
                callable =
                    Callable(name = "hasSpecialGetterName", params = emptyList(), isProperty = true),
            )
        val specialGetterReference = pathProviderForModule(module).forReference(specialGetterDri)
        assertThat(specialGetterReference.name).isEqualTo("hasSpecialGetterName")
        // Check that the JvmName is used for Java display
        val specialGetterSuffix =
            when (displayLanguage) {
                Language.KOTLIN -> "hasSpecialGetterName"
                Language.JAVA -> "specialGetterName()"
            }
        assertThat(specialGetterReference.url.urlSuffix())
            .isEqualTo("Foo.html#$specialGetterSuffix")
    }

    @Test
    fun `Correct links for regular property`() {
        val module =
            """
            object Foo {
                val regularVal = 0
            }
            """
                .render()

        val regularValDri =
            DRI(
                packageName = "androidx.example",
                classNames = "Foo",
                callable = Callable(name = "regularVal", params = emptyList(), isProperty = true),
            )
        val regularValReference = pathProviderForModule(module).forReference(regularValDri)
        assertThat(regularValReference.name).isEqualTo("regularVal")
        val regularValSuffix =
            when (displayLanguage) {
                Language.KOTLIN -> "regularVal"
                Language.JAVA -> "getRegularVal()"
            }
        assertThat(regularValReference.url.urlSuffix()).isEqualTo("Foo.html#$regularValSuffix")
    }

    private fun classGraph(module: DModule): ClassGraph = runBlocking {
        ConverterHolder(this@FilePathProviderTest, module).classGraph
    }

    private fun String.urlSuffix() = substringAfter("example/")

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun data() = listOf(arrayOf(Language.JAVA), arrayOf(Language.KOTLIN))
    }
}
