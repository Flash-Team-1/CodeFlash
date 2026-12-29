package dev.ide.core

import dev.ide.core.convert.JavaToKotlin
import kotlin.test.Test
import kotlin.test.assertTrue

/** The Java -> Kotlin file conversion: common constructs convert, the rest is warned about. */
class JavaToKotlinTest {

    @Test
    fun convertsACommonClass() {
        val result = JavaToKotlin.convert(
            """
            package demo;

            import java.util.List;

            public class Greeter extends Base implements Named {
                public static final String TAG = "Greeter";
                private final String name;
                private int count;

                public Greeter(String name) {
                    super();
                    this.name = name;
                }

                @Override
                public String greet(List<String> people) {
                    StringBuilder out = new StringBuilder();
                    for (int i = 0; i < people.size(); i++) {
                        out.append(people.get(i));
                    }
                    for (String person : people) {
                        System.out.println(person);
                    }
                    count++;
                    return out.toString();
                }

                public static int twice(int value) {
                    return value * 2;
                }
            }
            """.trimIndent(),
        )
        val text = result.text
        assertTrue("package demo" in text, text)
        assertTrue("import java.util.List" in text, text)
        assertTrue("open class Greeter : Base(), Named {" in text, text)
        assertTrue("private val name: String" in text, text)
        assertTrue("private var count: Int = 0" in text, text)
        assertTrue("constructor(name: String) : super() {" in text, text)
        assertTrue("override fun greet(people: List<String>): String {" in text, text)
        assertTrue("val out: StringBuilder = StringBuilder()" in text, text)
        assertTrue("for (i in 0 until people.size()) {" in text, text)
        assertTrue("for (person in people) {" in text, text)
        assertTrue("println(person)" in text, text)
        assertTrue("companion object {" in text, text)
        assertTrue("const val TAG: String = \"Greeter\"" in text, text)
        assertTrue("fun twice(value: Int): Int {" in text, text)
    }

    @Test
    fun warnsAboutWhatItCannotConvertFaithfully() {
        val result = JavaToKotlin.convert(
            """
            public class Risky {
                void run() {
                    try {
                        risky();
                    } catch (java.io.IOException | IllegalStateException e) {
                        System.out.println(e);
                    }
                    Object o = new Object();
                    if (o instanceof String s) {
                        System.out.println(s);
                    }
                }
            }
            """.trimIndent(),
        )
        assertTrue(result.warnings.any { "Multi-catch" in it }, result.warnings.toString())
        assertTrue(result.warnings.any { "Pattern-matching" in it }, result.warnings.toString())
    }
}
