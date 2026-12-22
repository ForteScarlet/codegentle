import love.forte.codegentle.common.naming.*
import love.forte.codegentle.common.ref.annotations
import love.forte.codegentle.common.ref.ref
import love.forte.codegentle.java.JavaFile
import love.forte.codegentle.java.JavaModifier
import love.forte.codegentle.java.naming.*
import love.forte.codegentle.java.ref.*
import love.forte.codegentle.java.spec.*
import love.forte.codegentle.java.strategy.JavaWriteStrategy
import love.forte.codegentle.java.writer.writeToJavaString
import love.forte.codegentle.kotlin.KotlinFile
import love.forte.codegentle.kotlin.spec.KotlinFunctionSpec
import love.forte.codegentle.kotlin.writeToKotlinString
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.URLClassLoader
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class GeneratedCodeTest {
    private val serializable = ClassName("java.io", "Serializable")
    private val number = ClassName("java.lang", "Number").ref()
    private val runnable = ClassName("java.lang", "Runnable").ref()

    private fun compile(
        vararg types: JavaTypeSpec,
        imports: Boolean = true,
        verify: (ClassLoader) -> Unit = {}
    ) {
        val root = createTempDirectory().toFile()
        try {
            val sources = types.map { type ->
                root.resolve("sample/${requireNotNull(type.name)}.java").apply {
                    parentFile.mkdirs()
                    val file = JavaFile("sample", type)
                    writeText(if (imports) buildString { file.writeTo(this, JavaWriteStrategy) } else file.writeToJavaString())
                }
            }
            val compiler = ToolProvider.getSystemJavaCompiler()
            val diagnostics = DiagnosticCollector<JavaFileObject>()
            val options = listOf("--release", "21", "-proc:none", "-classpath", root.path, "-d", root.path)
            compiler.getStandardFileManager(diagnostics, null, Charsets.UTF_8).use { files ->
                val units = files.getJavaFileObjectsFromFiles(sources)
                if (!compiler.getTask(null, files, diagnostics, options, null, units).call()) {
                    fail("javac ${Runtime.version()} $options\n" +
                        diagnostics.diagnostics.joinToString("\n") {
                            "${it.kind} ${it.source?.name}:${it.lineNumber}:${it.columnNumber} ${it.code} ${it.getMessage(null)}"
                        } + sources.joinToString("\n") { it.readText() })
                }
            }
            URLClassLoader(arrayOf(root.toURI().toURL())).use(verify)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun simpleRecord() {
        compile(JavaRecordTypeSpec("SimpleRecord") {
            addModifiers(JavaModifier.PUBLIC)
            addMainConstructorParameter(JavaClassNames.STRING.ref(), "value")
        })
    }

    @Test
    fun rejectsBrokenCall() {
        val failure = assertFailsWith<AssertionError> {
            compile(JavaSimpleTypeSpec(JavaTypeSpec.Kind.CLASS, "Broken") {
                addMethod(JavaMethodSpec("run") { addStatement("missing()") })
            })
        }
        assertContains(failure.message.orEmpty(), "compiler.err.cant.resolve")
    }

    @Test
    fun kotlinSource() {
        val root = createTempDirectory().toFile()
        try {
            val file = KotlinFile("sample".parseToPackageName()) {
                addFunction(KotlinFunctionSpec("hello", ClassName("kotlin", "Unit").ref()) {
                    addCode("println(42)")
                })
            }
            val source = root.resolve("sample/File.kt")
            source.parentFile.mkdirs()
            source.writeText(file.writeToKotlinString())
            val output = ByteArrayOutputStream()
            val stdlib = File(Unit::class.java.protectionDomain.codeSource.location.toURI())
            val result = K2JVMCompiler().exec(
                PrintStream(output), "-version", "-no-stdlib", "-no-reflect",
                "-classpath", stdlib.path, "-jvm-target", "21", "-d", root.resolve("classes").path, source.path
            )
            assertEquals(ExitCode.OK, result, "JVM 21\n$output")
            assertTrue(root.resolve("classes/sample/FileKt.class").exists(), output.toString())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun recordHeader() {
        val t = TypeVariableName("T").ref()
        compile(JavaRecordTypeSpec("Box") {
            addTypeVariable(t)
            addMainConstructorParameter(t, "value")
            addSuperinterface(serializable)
        }, JavaRecordTypeSpec("Empty") { addSuperinterface(serializable) })
    }

    @Test
    fun interfaces() {
        compile(
            JavaSimpleTypeSpec(JavaTypeSpec.Kind.INTERFACE, "Base") { addSuperinterface(serializable) },
            JavaSealedTypeSpec(JavaTypeSpec.Kind.SEALED_INTERFACE, "Parent") {
                addSuperinterface(ClassName("sample", "Base"))
                addPermit(ClassName("sample", "Child"))
            },
            JavaNonSealedTypeSpec(JavaTypeSpec.Kind.NON_SEALED_INTERFACE, "Child") {
                addSuperinterface(ClassName("sample", "Parent"))
            },
            JavaSimpleTypeSpec(JavaTypeSpec.Kind.CLASS, "Impl") {
                addSuperinterface(ClassName("sample", "Child"))
            }
        )
    }

    @Test
    fun retention() {
        compile(JavaAnnotationTypeSpec("Marker") {
            annotations.addRetention(AnnotationRetention.RUNTIME)
        }) { loader ->
            assertEquals(java.lang.annotation.RetentionPolicy.RUNTIME,
                loader.loadClass("sample.Marker").getAnnotation(java.lang.annotation.Retention::class.java).value)
        }
    }

    @Test
    fun documented() {
        val marker = JavaAnnotationTypeSpec("Marker") { annotations.addDocumented() }
        val file = JavaFile("sample", marker)
        assertContains(file.writeToJavaString(), "@java.lang.annotation.Documented")
        assertContains(buildString { file.writeTo(this, JavaWriteStrategy) }, "import java.lang.annotation.Documented;")
        compile(marker)
        compile(marker, imports = false)
    }

    private fun listField(bound: WildcardTypeName) = JavaSimpleTypeSpec(JavaTypeSpec.Kind.CLASS, "Values") {
        addTypeVariable(TypeVariableName("T", number, runnable).ref())
        addField(JavaFieldSpec(ParameterizedTypeName(ClassName("java.util", "List"), bound.ref()).ref(), "values"))
    }

    @Test
    fun wildcard() {
        compile(listField(LowerWildcardTypeName(number)))
        compile(listField(UpperWildcardTypeName(number)))
        for (bound in listOf(LowerWildcardTypeName(listOf(number, runnable)), UpperWildcardTypeName(listOf(number, runnable)))) {
            assertFailsWith<IllegalArgumentException> { compile(listField(bound)) }
        }
    }

    @Test
    fun annotationArrays() {
        for (values in listOf(emptyArray(), arrayOf("%V"), arrayOf("first", "%V"))) {
            val marker = JavaAnnotationTypeSpec("Marker") {
                annotations.addSuppressWarnings(*values)
                annotations.addGenerated(values, comments = "literal %V")
                when (values.size) {
                    0 -> annotations.addTarget()
                    1 -> annotations.addTarget("TYPE")
                    else -> annotations.addTarget("TYPE", "FIELD")
                }
            }
            val text = JavaFile("sample", marker).writeToJavaString()
            val expected = when (values.size) {
                0 -> "{}"
                1 -> "\"%V\""
                else -> "{\"first\", \"%V\"}"
            }
            assertContains(text, "@SuppressWarnings($expected)")
            assertContains(text, "@javax.annotation.processing.Generated(value = $expected, comments = \"literal %V\")")
            compile(marker)
        }
    }

    @Test
    fun missingRequiredValues() {
        assertFailsWith<IllegalArgumentException> { JavaAnnotationTypeSpec("Marker") { annotations.addRetention() } }
        assertFailsWith<IllegalArgumentException> { JavaAnnotationTypeSpec("Marker") { annotations.addGenerated() } }
    }

    @Test
    fun recordInstances() {
        val person = JavaRecordTypeSpec("Person") {
            addModifiers(JavaModifier.PUBLIC)
            addMainConstructorParameter(JavaClassNames.STRING.ref(), "name")
            addField(JavaFieldSpec(JavaPrimitiveTypeNames.INT.ref(), "starts") {
                addModifiers(JavaModifier.PUBLIC, JavaModifier.STATIC)
            })
            addStaticBlock("static { starts++; }\n")
            addMethod(JavaMethodSpec("displayName") {
                addModifiers(JavaModifier.PUBLIC)
                returns(JavaClassNames.STRING.ref())
                addStatement("return name.toUpperCase(java.util.Locale.ROOT)")
            })
        }
        val product = JavaRecordTypeSpec("Product") {
            addModifiers(JavaModifier.PUBLIC)
            addMainConstructorParameter(JavaPrimitiveTypeNames.DOUBLE.ref(), "price")
            addMethod(JavaMethodSpec {
                addModifiers(JavaModifier.PUBLIC)
                addStatement("this(1.0)")
            })
            compactConstructor { addCode("if (!(price > 0)) throw new IllegalArgumentException();\n") }
            addMethod(JavaMethodSpec("isValid") {
                addModifiers(JavaModifier.PUBLIC)
                returns(JavaPrimitiveTypeNames.BOOLEAN.ref())
                addStatement("return price > 0")
            })
        }
        compile(person, product) { loader ->
            val people = loader.loadClass("sample.Person")
            val constructor = people.getConstructor(String::class.java)
            val first = constructor.newInstance("Ann")
            val second = constructor.newInstance("Bob")
            val display = people.getMethod("displayName")
            assertEquals("ANN", display.invoke(first))
            assertEquals("BOB", display.invoke(second))
            assertEquals(1, people.getField("starts").getInt(null))

            val products = loader.loadClass("sample.Product")
            assertEquals(1.0, products.getMethod("price").invoke(products.getConstructor().newInstance()))
            val create = products.getConstructor(Double::class.javaPrimitiveType)
            assertEquals(true, products.getMethod("isValid").invoke(create.newInstance(1.0)))
            val failure = assertFailsWith<java.lang.reflect.InvocationTargetException> { create.newInstance(0.0) }
            assertIs<IllegalArgumentException>(failure.cause)
        }
    }
}
