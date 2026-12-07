package com.reynanfc.ticketrush

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Checks the module boundaries of ADR 0003 by reading the imports of the main sources:
 * a module may use another module only through its `api` package.
 *
 * A plain text check, without a library like ArchUnit: enough while the modules live in one source tree.
 * In step 6 the compiler takes over, because each service becomes its own project.
 */
class ModuleBoundariesTest {

    private val sourceRoot = File("src/main/kotlin/com/reynanfc/ticketrush")
    private val modules = listOf("catalog", "inventory", "order")

    @Test
    fun `modules should import each other only through the api package`() {
        val violations = modules.flatMap { module ->
            File(sourceRoot, module).walk()
                .filter { it.extension == "kt" }
                .flatMap { file ->
                    file.readLines()
                        .filter { it.startsWith("import com.reynanfc.ticketrush.") }
                        .map { it.removePrefix("import com.reynanfc.ticketrush.") }
                        .filter { imported ->
                            val target = imported.substringBefore('.')
                            target in modules && target != module && !imported.startsWith("$target.api.")
                        }
                        .map { "${file.relativeTo(sourceRoot)} imports $it" }
                }
        }

        assertTrue(violations.isEmpty(), "Module boundary violations:\n" + violations.joinToString("\n"))
    }
}
