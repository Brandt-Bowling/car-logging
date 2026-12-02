package com.example.car_logger

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArchitectureGateTest {

    private val forbiddenPatterns = listOf(
        "com.google.android.gms.auth.api.signin" to Regex("""com\.google\.android\.gms\.auth\.api\.signin"""),
        "GoogleSignIn*" to Regex("""\bGoogleSignIn(?:Account|Client|Options|StatusCodes)?\b"""),
        "toGoogleSignInAccount" to Regex("""\btoGoogleSignInAccount\b"""),
        "GoogleAccountCredential" to Regex("""\bGoogleAccountCredential\b""")
    )

    private fun findForbiddenUsages(fileName: String, content: String): List<String> {
        val violations = mutableListOf<String>()
        content.lineSequence().forEachIndexed { index, line ->
            for ((label, regex) in forbiddenPatterns) {
                if (regex.containsMatchIn(line)) {
                    violations.add("$fileName:${index + 1} matches $label -> ${line.trim()}")
                }
            }
        }
        return violations
    }

    private fun resolveMainSourceDir(): File {
        val candidates = listOf(File("src/main"), File("app/src/main"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main from ${File(".").absolutePath}")
    }

    @Test
    fun `production sources contain zero legacy GoogleSignIn or GoogleAccountCredential references`() {
        val mainDir = resolveMainSourceDir()
        val sourceFiles = mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .toList()
        assertTrue("Expected non-empty production source tree under ${mainDir.path}", sourceFiles.isNotEmpty())

        val violations = sourceFiles.flatMap { file ->
            findForbiddenUsages(file.relativeTo(mainDir).path, file.readText())
        }
        assertTrue(
            "Legacy GoogleSignIn references are forbidden:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun `architecture gate detector catches every forbidden legacy symbol`() {
        val samples = listOf(
            "import com.google.android.gms.auth.api.signin.GoogleSignIn",
            "val acct: GoogleSignInAccount? = null",
            "val client: GoogleSignInClient",
            "val opts = GoogleSignInOptions.DEFAULT_SIGN_IN",
            "val gsa = result.toGoogleSignInAccount()",
            "val cred = GoogleAccountCredential.usingOAuth2(ctx, scopes)"
        )
        for (sample in samples) {
            val hits = findForbiddenUsages("Sample.kt", sample)
            assertTrue("Expected gate to catch: $sample", hits.isNotEmpty())
        }
    }
}
