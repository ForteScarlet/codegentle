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
package love.forte.codegentle.java

import love.forte.codegentle.common.code.CodeValue
import love.forte.codegentle.common.naming.parseToPackageName
import love.forte.codegentle.common.ref.ref
import love.forte.codegentle.java.naming.JavaClassNames
import love.forte.codegentle.java.naming.JavaPrimitiveTypeNames
import love.forte.codegentle.java.spec.JavaFieldSpec
import love.forte.codegentle.java.spec.JavaMethodSpec
import love.forte.codegentle.java.spec.JavaParameterSpec
import love.forte.codegentle.java.spec.JavaRecordTypeSpec
import love.forte.codegentle.java.strategy.ToStringJavaWriteStrategy
import love.forte.codegentle.java.writer.writeToJavaString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class JavaRecordInitializerBlockTest {

    @Test
    fun derivedDisplayName() {
        val record = JavaRecordTypeSpec("Person") {
            addModifiers(JavaModifier.PUBLIC)
            addMainConstructorParameter(JavaParameterSpec("name", JavaClassNames.STRING.ref()))
            addMethod(JavaMethodSpec("displayName") {
                addModifiers(JavaModifier.PUBLIC)
                returns(JavaClassNames.STRING.ref())
                addStatement("return name.toUpperCase()")
            })
        }
        assertEquals(
            """
            |package com.example;
            |
            |public record Person(String name) {
            |    public String displayName() {
            |        return name.toUpperCase();
            |    }
            |}
            """.trimMargin(),
            JavaFile("com.example", record).writeToJavaString()
        )
    }

    @Test
    fun compactConstructor() {
        val record = JavaRecordTypeSpec("Product") {
            addModifiers(JavaModifier.PUBLIC)
            addMainConstructorParameter(JavaParameterSpec("price", JavaPrimitiveTypeNames.DOUBLE.ref()))
            compactConstructor(CodeValue("if (!(price > 0)) throw new IllegalArgumentException();"))
            addMethod(JavaMethodSpec("isValid") {
                addModifiers(JavaModifier.PUBLIC)
                returns(JavaPrimitiveTypeNames.BOOLEAN.ref())
                addStatement("return price > 0")
            })
        }
        assertEquals(
            """
            |package com.example;
            |
            |public record Product(double price) {
            |    public Product {
            |        if (!(price > 0)) throw new IllegalArgumentException();
            |    }
            |
            |    public boolean isValid() {
            |        return price > 0;
            |    }
            |}
            """.trimMargin(),
            JavaFile("com.example", record).writeToJavaString()
        )
    }

    @Test
    fun rejectsInstanceState() {
        assertFailsWith<IllegalArgumentException> {
            JavaRecordTypeSpec("Person") { addInitializerBlock("System.out.println(name);") }
        }
        assertFailsWith<IllegalArgumentException> {
            JavaRecordTypeSpec("Product") {
                addField(JavaFieldSpec(JavaPrimitiveTypeNames.BOOLEAN.ref(), "isValid"))
            }
        }
    }

    @Test
    fun rejectsDuplicateCanonicalConstructors() {
        assertFailsWith<IllegalArgumentException> {
            JavaRecordTypeSpec("Product") {
                compactConstructor(CodeValue())
                compactConstructor(CodeValue())
            }
        }
        val price = JavaParameterSpec("price", JavaPrimitiveTypeNames.DOUBLE.ref())
        assertFailsWith<IllegalArgumentException> {
            JavaRecordTypeSpec("Product") {
                addMainConstructorParameter(price)
                addMethod(JavaMethodSpec { addParameter(price) })
                compactConstructor(CodeValue())
            }
        }
    }

    @Test
    fun testRecordWithoutInitializerBlock() {
        val record = JavaRecordTypeSpec("SimpleRecord") {
            addModifiers(JavaModifier.PUBLIC)

            // Add record components
            addMainConstructorParameter(
                JavaParameterSpec("value", JavaClassNames.STRING.ref()) { }
            )

            // Add a method without initializer block
            addMethod(
                JavaMethodSpec("getValue") {
                    addModifiers(JavaModifier.PUBLIC)
                    returns(JavaClassNames.STRING.ref())
                    addStatement("return value")
                }
            )
        }

        val file = JavaFile("com.example".parseToPackageName(), record)
        val generatedCode = buildString { file.writeTo(this, ToStringJavaWriteStrategy) }

        val expectedCode = """
            |package com.example;
            |
            |public record SimpleRecord(String value) {
            |    public String getValue() {
            |        return value;
            |    }
            |}
        """.trimMargin()

        assertEquals(expectedCode, generatedCode)
    }
}
