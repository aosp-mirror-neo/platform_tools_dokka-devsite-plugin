/*
 * Copyright 2020 The Android Open Source Project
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

package com.google.devsite.renderer.converters

import org.jetbrains.dokka.links.Callable
import org.jetbrains.dokka.links.JavaClassReference
import org.jetbrains.dokka.links.Nullable
import org.jetbrains.dokka.links.RecursiveType
import org.jetbrains.dokka.links.StarProjection
import org.jetbrains.dokka.links.TypeConstructor
import org.jetbrains.dokka.links.TypeParam
import org.jetbrains.dokka.links.TypeReference
import org.jetbrains.dokka.links.Vararg

/**
 * Returns the anchor for a symbol, without the leading #.
 *
 * The default format is in Java 12 style: `foo(Foo,Bar)` for functions and `foo` for properties.
 *
 * If [openOverride] and [closeOverride] are specified, they will be used to open and close both the
 * receiver string (for extensions) and parameter string. If they are not specified, "(" and ")"
 * will be used for the receiver string for all callables, and the parameter string for functions.
 * There is no parameter string for properties if the open/close overrides are not specified.
 */
internal fun Callable.anchor(
    openOverride: String? = null,
    separator: String = ",",
    closeOverride: String? = null,
): String {
    if ((openOverride == null) != (closeOverride == null)) {
        error("`openOverride` and `closeOverride` must be both null or both non-null")
    }
    val open = openOverride ?: "("
    val close = closeOverride ?: ")"

    val receiverStr = if (receiver == null) "" else "$open${receiver!!.name()}$close."
    val paramsString =
        if (isProperty) {
            // Properties don't have parameters, only include open/close if explicitly requested
            openOverride?.let { open + close }.orEmpty()
        } else {
            // Function, generate parameter string
            open + params.joinToString(separator) { it.name() } + close
        }
    return "$receiverStr$name$paramsString"
}

private fun TypeReference.name(): String =
    when (this) {
        is JavaClassReference -> name
        is TypeConstructor -> fullyQualifiedName
        is Nullable -> wrapped.name()
        // Parameters aren't used in kdoc links, so this is only relevant for Java linking to Kotlin
        // Anything with multiple bounds in Java code is linked as the first bound....
        // (see "simple" integration test Fraggy#createType)
        is TypeParam -> bounds.first().name()
        is RecursiveType,
        StarProjection -> ""
        // Previously when Vararg was not a separate link type, they were linked as arrays. Maintain
        // the previous behavior by using the correct array based on element type.
        is Vararg -> {
            when (elementType.name()) {
                "kotlin.Boolean" -> "kotlin.BooleanArray"
                "kotlin.ByteArray" -> "kotlin.ByteArray"
                "kotlin.Char" -> "kotlin.CharArray"
                "kotlin.Double" -> "kotlin.DoubleArray"
                "kotlin.Float" -> "kotlin.FloatArray"
                "kotlin.Int" -> "kotlin.IntArray"
                "kotlin.Long" -> "kotlin.LongArray"
                "kotlin.Short" -> "kotlin.ShortArray"
                else -> "kotlin.Array"
            }
        }
    }
