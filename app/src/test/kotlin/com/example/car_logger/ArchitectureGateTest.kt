package com.example.car_logger

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArchitectureGateTest {

    private val forbiddenPatterns = listOf(
        "com.google.android.gms.auth.api.signin" to Regex("""com\.google\.android\.gms\.auth\.api\.signin"""),
        "GoogleSignIn*" to Regex("""\bGoogleSignIn\w*\b"""),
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

    private fun resolveAppSrcDir(): File {
        val candidates = listOf(File("src"), File("app/src"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src from ${File(".").absolutePath}")
    }

    @Test
    fun `app sources contain zero legacy GoogleSignIn or GoogleAccountCredential references`() {
        val srcDir = resolveAppSrcDir()
        val scannableExtensions = setOf("kt", "java", "xml")
        val sourceFiles = srcDir.walkTopDown()
            .filter {
                it.isFile &&
                    it.extension in scannableExtensions &&
                    it.name != "ArchitectureGateTest.kt"
            }
            .toList()
        assertTrue("Expected non-empty source tree under ${srcDir.path}", sourceFiles.isNotEmpty())

        val violations = sourceFiles.flatMap { file ->
            findForbiddenUsages(file.relativeTo(srcDir).path, file.readText())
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
            "val result: GoogleSignInResult",
            "val gsa = result.toGoogleSignInAccount()",
            "val cred = GoogleAccountCredential.usingOAuth2(ctx, scopes)"
        )
        for (sample in samples) {
            val hits = findForbiddenUsages("Sample.kt", sample)
            assertTrue("Expected gate to catch: $sample", hits.isNotEmpty())
        }
    }
}
