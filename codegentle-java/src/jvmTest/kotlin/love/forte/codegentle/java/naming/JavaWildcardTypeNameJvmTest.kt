/*
 * Copyright (C) 2025-2026 Forte Scarlet
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package love.forte.codegentle.java.naming

import love.forte.codegentle.common.naming.LowerWildcardTypeName
import love.forte.codegentle.common.naming.UpperWildcardTypeName
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Proxy
import java.lang.reflect.WildcardType as ReflectWildcardType
import javax.lang.model.type.NoType
import javax.lang.model.type.TypeKind
import javax.lang.model.type.TypeMirror
import javax.lang.model.type.TypeVisitor
import javax.lang.model.type.WildcardType as ModelWildcardType
import kotlin.test.Test
import kotlin.test.assertIs

class JavaWildcardTypeNameJvmTest {
    @Test
    fun convertsReflectiveExtendsWildcard() {
        assertIs<LowerWildcardTypeName>(reflectiveWildcard("extendsBound").toWildcardTypeName())
    }

    @Test
    fun convertsReflectiveSuperWildcard() {
        assertIs<UpperWildcardTypeName>(reflectiveWildcard("superBound").toWildcardTypeName())
    }

    @Test
    fun convertsLanguageModelExtendsWildcard() {
        val wildcard = modelWildcard(extendsType = voidTypeMirror())

        assertIs<LowerWildcardTypeName>(wildcard.toWildcardTypeName())
    }

    @Test
    fun convertsLanguageModelSuperWildcard() {
        val wildcard = modelWildcard(superType = voidTypeMirror())

        assertIs<UpperWildcardTypeName>(wildcard.toWildcardTypeName())
    }

    private fun reflectiveWildcard(fieldName: String): ReflectWildcardType {
        val parameterizedType = WildcardFields::class.java.getDeclaredField(fieldName).genericType as ParameterizedType
        return parameterizedType.actualTypeArguments.single() as ReflectWildcardType
    }

    private fun modelWildcard(
        extendsType: TypeMirror? = null,
        superType: TypeMirror? = null,
    ): ModelWildcardType = Proxy.newProxyInstance(
        ModelWildcardType::class.java.classLoader,
        arrayOf(ModelWildcardType::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getExtendsBound" -> extendsType
            "getSuperBound" -> superType
            else -> error("Unexpected WildcardType method: ${method.name}")
        }
    } as ModelWildcardType

    @Suppress("UNCHECKED_CAST")
    private fun voidTypeMirror(): NoType = Proxy.newProxyInstance(
        NoType::class.java.classLoader,
        arrayOf(NoType::class.java),
    ) { proxy, method, arguments ->
        when (method.name) {
            "accept" -> {
                val visitor = arguments!![0] as TypeVisitor<Any?, Any?>
                visitor.visitNoType(proxy as NoType, arguments[1])
            }

            "getKind" -> TypeKind.VOID
            else -> error("Unexpected NoType method: ${method.name}")
        }
    } as NoType

    @Suppress("unused")
    private class WildcardFields {
        val extendsBound: MutableList<out Number>? = null
        val superBound: MutableList<in Number>? = null
    }
}